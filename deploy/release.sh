#!/usr/bin/env bash
# AI 健康问诊项目 · 单台云服务器零停机蓝绿发布与回滚脚本
set -euo pipefail

DEPLOY_ROOT="${DEPLOY_ROOT:-/opt/ai-health}"
NGINX_CONF_DIR="${NGINX_CONF_DIR:-/etc/nginx/conf.d}"
KEEP_RELEASES="${KEEP_RELEASES:-5}"

BACKEND_UPSTREAM_FILE="${NGINX_CONF_DIR}/ai-health-backend-upstream.inc"
AI_UPSTREAM_FILE="${NGINX_CONF_DIR}/ai-health-ai-upstream.inc"

log() {
  printf '[%s] %s\n' "$(date '+%Y-%m-%d %H:%M:%S')" "$*"
}

die() {
  log "ERROR: $*" >&2
  exit 1
}

usage() {
  cat <<'EOF'
用法：
  release.sh backend <jar_path>            蓝绿发布 Java 后端（8080 <-> 8081）
  release.sh ai <ai_service_dir>           蓝绿发布 Python AI 服务（8000 <-> 8001）
  release.sh admin <dist_dir>              原子切换管理后台静态产物（releases -> current）
  release.sh h5 <dist_dir>                 原子切换患者端 H5 静态产物（releases -> current）
  release.sh nginx <conf_path>             原子更新 Nginx 配置、校验并重载生效
  release.sh rollback <backend|ai|admin|h5> 一键回滚至上一版本 / 另一槽位
  release.sh status                        查看各端当前活跃槽位与版本软链
EOF
}

# 生成唯一时间戳版本目录名，避免同秒多次发布冲突
next_release_tag() {
  local base_dir="$1"
  local tag
  tag="$(date '+%Y%m%d_%H%M%S')"
  if [[ -e "${base_dir}/${tag}" ]]; then
    local seq=1
    while [[ -e "${base_dir}/${tag}_${seq}" ]]; do
      seq=$((seq + 1))
    done
    tag="${tag}_${seq}"
  fi
  printf '%s' "$tag"
}

# 解析 upstream .inc 文件中当前活跃端口，不存在时返回默认端口
read_active_port() {
  local inc_file="$1"
  local default_port="$2"
  if [[ -f "$inc_file" ]]; then
    local port
    port="$(grep -oE '127\.0\.0\.1:[0-9]+' "$inc_file" | head -n 1 | cut -d: -f2 || true)"
    if [[ -n "$port" ]]; then
      printf '%s' "$port"
      return 0
    fi
  fi
  printf '%s' "$default_port"
}

# 计算另一蓝绿槽位端口
peer_port() {
  local current="$1"
  local port_a="$2"
  local port_b="$3"
  if [[ "$current" == "$port_a" ]]; then
    printf '%s' "$port_b"
  else
    printf '%s' "$port_a"
  fi
}

# 轮询本机 HTTP 健康检查接口直到就绪
wait_for_health() {
  local url="$1"
  local max_seconds="$2"
  local i=0
  log "正在等待健康检查就绪: ${url}（最长 ${max_seconds}s）"
  while (( i < max_seconds )); do
    if curl -fsS --max-time 2 "$url" >/dev/null 2>&1; then
      log "健康检查通过: ${url}"
      return 0
    fi
    sleep 1
    i=$((i + 1))
  done
  return 1
}

# 原子更新 Nginx upstream 文件并重载，校验失败自动恢复原文件
switch_nginx_upstream() {
  local inc_file="$1"
  local target_port="$2"
  local backup_file=""
  local had_original=0

  mkdir -p "$(dirname "$inc_file")"
  if [[ -f "$inc_file" ]]; then
    had_original=1
    backup_file="$(mktemp)"
    cp -a "$inc_file" "$backup_file"
  fi

  local tmp_file
  tmp_file="$(mktemp "$(dirname "$inc_file")/.upstream.XXXXXX")"
  printf 'server 127.0.0.1:%s max_fails=3 fail_timeout=10s;\n' "$target_port" > "$tmp_file"
  chmod 644 "$tmp_file"
  mv -f "$tmp_file" "$inc_file"

  if ! nginx -t >/dev/null 2>&1; then
    if (( had_original == 1 )); then
      mv -f "$backup_file" "$inc_file"
    else
      rm -f "$inc_file"
    fi
    die "nginx -t 配置校验失败，已自动回退 upstream 文件"
  fi

  rm -f "$backup_file"
  nginx -s reload
  log "Nginx 流量已切换至端口 ${target_port}"
}

# 清理超出 KEEP_RELEASES 的历史版本目录，绝不删除任何仍被软链引用的版本
cleanup_old_releases() {
  local service_dir="$1"
  local releases_dir="${service_dir}/releases"
  shift
  local protected_names=("$@")

  [[ -d "$releases_dir" ]] || return 0

  local dirs=()
  while IFS= read -r entry; do
    [[ -n "$entry" ]] && dirs+=("$entry")
  done < <(ls -1t "$releases_dir" 2>/dev/null || true)

  local total="${#dirs[@]}"
  if (( total <= KEEP_RELEASES )); then
    return 0
  fi

  local idx
  for (( idx = KEEP_RELEASES; idx < total; idx++ )); do
    local name="${dirs[$idx]}"
    local full_path="${releases_dir}/${name}"
    local is_protected=0
    local p_path
    for p_path in "${protected_names[@]}"; do
      if [[ -n "$p_path" && "$p_path" == "$full_path" ]]; then
        is_protected=1
        break
      fi
    done
    if (( is_protected == 0 )); then
      rm -rf "$full_path"
      log "已清理历史版本: ${full_path}"
    fi
  done
}

resolve_link_target() {
  local link_path="$1"
  if [[ -L "$link_path" ]]; then
    readlink "$link_path" || true
  fi
}

deploy_backend() {
  local jar_path="${1:-}"
  [[ -f "$jar_path" ]] || die "找不到后端 JAR 文件: ${jar_path}"

  local service_dir="${DEPLOY_ROOT}/backend"
  local releases_dir="${service_dir}/releases"
  mkdir -p "$releases_dir"

  local active_port target_port
  active_port="$(read_active_port "$BACKEND_UPSTREAM_FILE" "8080")"
  target_port="$(peer_port "$active_port" "8080" "8081")"

  local tag release_dir
  tag="$(next_release_tag "$releases_dir")"
  release_dir="${releases_dir}/${tag}"
  mkdir -p "$release_dir"
  cp -f "$jar_path" "${release_dir}/app.jar"

  ln -sfn "$release_dir" "${service_dir}/slot-${target_port}"
  log "已部署后端版本 ${tag} 到空闲槽位 ${target_port}（当前在线端口: ${active_port}）"

  systemctl restart "ai-health-backend@${target_port}"
  if ! wait_for_health "http://127.0.0.1:${target_port}/api/health/ping" 60; then
    systemctl stop "ai-health-backend@${target_port}" || true
    die "新后端槽位 ${target_port} 健康检查超时，已停止新实例，线上端口 ${active_port} 不受影响"
  fi

  switch_nginx_upstream "$BACKEND_UPSTREAM_FILE" "$target_port"

  sleep 5
  if systemctl is-active --quiet "ai-health-backend@${active_port}"; then
    log "正在优雅停止旧后端槽位 ${active_port}"
    systemctl stop "ai-health-backend@${active_port}" || true
  fi

  cleanup_old_releases "$service_dir" \
    "$(resolve_link_target "${service_dir}/slot-8080")" \
    "$(resolve_link_target "${service_dir}/slot-8081")"
  log "后端零停机发布完成，当前活跃端口: ${target_port}"
}

deploy_ai() {
  local source_dir="${1:-}"
  [[ -d "$source_dir" && -f "${source_dir}/pyproject.toml" ]] || die "无效的 ai-service 目录: ${source_dir}"

  local service_dir="${DEPLOY_ROOT}/ai-service"
  local releases_dir="${service_dir}/releases"
  mkdir -p "$releases_dir"

  local active_port target_port
  active_port="$(read_active_port "$AI_UPSTREAM_FILE" "8000")"
  target_port="$(peer_port "$active_port" "8000" "8001")"

  local tag release_dir
  tag="$(next_release_tag "$releases_dir")"
  release_dir="${releases_dir}/${tag}"
  mkdir -p "$release_dir"

  # 复制源码并排除本地虚拟环境、缓存与 .env 文件
  tar -C "$source_dir" \
    --exclude='.venv' \
    --exclude='__pycache__' \
    --exclude='.pytest_cache' \
    --exclude='.env' \
    -cf - . | tar -C "$release_dir" -xf -

  log "正在同步 AI 服务生产依赖（uv sync --frozen --no-dev）"
  uv --directory "$release_dir" sync --frozen --no-dev

  ln -sfn "$release_dir" "${service_dir}/slot-${target_port}"
  log "已部署 AI 服务版本 ${tag} 到空闲槽位 ${target_port}（当前在线端口: ${active_port}）"

  systemctl restart "ai-health-ai@${target_port}"
  if ! wait_for_health "http://127.0.0.1:${target_port}/health" 45; then
    systemctl stop "ai-health-ai@${target_port}" || true
    die "新 AI 服务槽位 ${target_port} 健康检查超时，已停止新实例，线上端口 ${active_port} 不受影响"
  fi

  switch_nginx_upstream "$AI_UPSTREAM_FILE" "$target_port"

  sleep 5
  if systemctl is-active --quiet "ai-health-ai@${active_port}"; then
    log "正在优雅停止旧 AI 服务槽位 ${active_port}"
    systemctl stop "ai-health-ai@${active_port}" || true
  fi

  cleanup_old_releases "$service_dir" \
    "$(resolve_link_target "${service_dir}/slot-8000")" \
    "$(resolve_link_target "${service_dir}/slot-8001")"
  log "AI 服务零停机发布完成，当前活跃端口: ${target_port}"
}

# 静态站点显示名称映射
static_label() {
  case "$1" in
    admin) printf '%s' "管理后台" ;;
    h5) printf '%s' "患者端 H5" ;;
    *) printf '%s' "$1" ;;
  esac
}

# 通用静态产物原子发布（适用于 admin 与 h5）
deploy_static() {
  local kind="$1"
  local dist_dir="${2:-}"
  local label
  label="$(static_label "$kind")"
  [[ -d "$dist_dir" && -f "${dist_dir}/index.html" ]] || die "无效的 ${kind} dist 目录（缺少 index.html）: ${dist_dir}"

  local service_dir="${DEPLOY_ROOT}/${kind}"
  local releases_dir="${service_dir}/releases"
  mkdir -p "$releases_dir"

  local tag release_dir
  tag="$(next_release_tag "$releases_dir")"
  release_dir="${releases_dir}/${tag}"
  mkdir -p "$release_dir"
  cp -a "${dist_dir}/." "$release_dir/"
  chmod -R a+rX "$release_dir"

  ln -sfn "$release_dir" "${service_dir}/current"
  log "${label}已原子切换至版本 ${tag}"

  cleanup_old_releases "$service_dir" "$(resolve_link_target "${service_dir}/current")"
}

# 原子更新 Nginx 主配置：先备份至 shared/，校验通过后 reload，失败自动回退
deploy_nginx() {
  local src_conf="${1:-}"
  [[ -f "$src_conf" ]] || die "找不到 Nginx 配置文件: ${src_conf}"

  local target_conf="${NGINX_CONF_DIR}/ai-health.conf"
  local shared_dir="${DEPLOY_ROOT}/shared"
  local backup_file=""
  local had_original=0

  mkdir -p "$NGINX_CONF_DIR" "$shared_dir"
  if [[ -f "$target_conf" ]]; then
    had_original=1
    backup_file="${shared_dir}/ai-health.conf.bak.$(next_release_tag "$shared_dir")"
    cp -a "$target_conf" "$backup_file"
    log "已备份原 Nginx 配置: ${backup_file}"
  fi

  local tmp_file
  tmp_file="$(mktemp "${NGINX_CONF_DIR}/.ai-health.conf.XXXXXX")"
  cp -f "$src_conf" "$tmp_file"
  chmod 644 "$tmp_file"
  mv -f "$tmp_file" "$target_conf"

  if ! nginx -t >/dev/null 2>&1; then
    if (( had_original == 1 )); then
      cp -a "$backup_file" "$target_conf"
    else
      rm -f "$target_conf"
    fi
    die "nginx -t 配置校验失败，已自动回退 Nginx 配置"
  fi

  nginx -s reload
  log "Nginx 主配置已更新并重载生效"
}

rollback_backend_or_ai() {
  local kind="$1"
  local inc_file port_a port_b health_path unit_prefix
  if [[ "$kind" == "backend" ]]; then
    inc_file="$BACKEND_UPSTREAM_FILE"
    port_a="8080"
    port_b="8081"
    health_path="/api/health/ping"
    unit_prefix="ai-health-backend"
  else
    inc_file="$AI_UPSTREAM_FILE"
    port_a="8000"
    port_b="8001"
    health_path="/health"
    unit_prefix="ai-health-ai"
  fi

  local service_dir="${DEPLOY_ROOT}/${kind}"
  local active_port target_port
  active_port="$(read_active_port "$inc_file" "$port_a")"
  target_port="$(peer_port "$active_port" "$port_a" "$port_b")"

  local target_slot="${service_dir}/slot-${target_port}"
  [[ -e "${target_slot}" ]] || die "备用槽位 ${target_port} 无历史部署版本，无法回滚"

  log "准备将 ${kind} 从端口 ${active_port} 回滚至备用槽位 ${target_port}（$(resolve_link_target "$target_slot")）"
  systemctl start "${unit_prefix}@${target_port}"
  if ! wait_for_health "http://127.0.0.1:${target_port}${health_path}" 45; then
    systemctl stop "${unit_prefix}@${target_port}" || true
    die "回滚目标槽位 ${target_port} 启动或健康检查失败，取消切流"
  fi

  switch_nginx_upstream "$inc_file" "$target_port"
  sleep 5
  if systemctl is-active --quiet "${unit_prefix}@${active_port}"; then
    systemctl stop "${unit_prefix}@${active_port}" || true
  fi
  log "${kind} 已成功回滚至端口 ${target_port}"
}

# 通用静态产物回滚（适用于 admin 与 h5）
rollback_static() {
  local kind="$1"
  local label
  label="$(static_label "$kind")"
  local service_dir="${DEPLOY_ROOT}/${kind}"
  local releases_dir="${service_dir}/releases"
  local current_target
  current_target="$(resolve_link_target "${service_dir}/current")"
  [[ -d "$releases_dir" ]] || die "未找到 ${kind} releases 目录"

  local prev_dir=""
  local found_current=0
  local entry
  while IFS= read -r entry; do
    [[ -n "$entry" ]] || continue
    local full_path="${releases_dir}/${entry}"
    if [[ "$full_path" == "$current_target" ]]; then
      found_current=1
      continue
    fi
    if (( found_current == 1 )) || [[ -z "$current_target" ]]; then
      prev_dir="$full_path"
      break
    fi
  done < <(ls -1t "$releases_dir" 2>/dev/null || true)

  # 若 current 指向已不在倒序列表中或已经是倒数位置，兜底取第一个不等于 current 的版本
  if [[ -z "$prev_dir" ]]; then
    while IFS= read -r entry; do
      [[ -n "$entry" ]] || continue
      local full_path="${releases_dir}/${entry}"
      if [[ "$full_path" != "$current_target" ]]; then
        prev_dir="$full_path"
        break
      fi
    done < <(ls -1t "$releases_dir" 2>/dev/null || true)
  fi

  [[ -n "$prev_dir" && -f "${prev_dir}/index.html" ]] || die "未找到可回滚的历史 ${kind} 版本"
  ln -sfn "$prev_dir" "${service_dir}/current"
  log "${label}已回滚至版本: $(basename "$prev_dir")"
}

show_status() {
  local backend_port ai_port
  backend_port="$(read_active_port "$BACKEND_UPSTREAM_FILE" "8080")"
  ai_port="$(read_active_port "$AI_UPSTREAM_FILE" "8000")"

  printf '=== AI 健康问诊单机部署状态 (%s) ===\n' "$DEPLOY_ROOT"
  printf 'Backend 活跃端口 : %s\n' "$backend_port"
  printf '  slot-8080      : %s\n' "$(resolve_link_target "${DEPLOY_ROOT}/backend/slot-8080" || echo '未部署')"
  printf '  slot-8081      : %s\n' "$(resolve_link_target "${DEPLOY_ROOT}/backend/slot-8081" || echo '未部署')"
  printf 'AI 服务活跃端口  : %s\n' "$ai_port"
  printf '  slot-8000      : %s\n' "$(resolve_link_target "${DEPLOY_ROOT}/ai-service/slot-8000" || echo '未部署')"
  printf '  slot-8001      : %s\n' "$(resolve_link_target "${DEPLOY_ROOT}/ai-service/slot-8001" || echo '未部署')"
  printf 'Admin 当前版本   : %s\n' "$(resolve_link_target "${DEPLOY_ROOT}/admin/current" || echo '未部署')"
  printf 'H5 当前版本      : %s\n' "$(resolve_link_target "${DEPLOY_ROOT}/h5/current" || echo '未部署')"
}

main() {
  local cmd="${1:-}"
  case "$cmd" in
    backend)
      shift
      deploy_backend "$@"
      ;;
    ai)
      shift
      deploy_ai "$@"
      ;;
    admin|h5)
      shift
      deploy_static "$cmd" "$@"
      ;;
    nginx)
      shift
      deploy_nginx "$@"
      ;;
    rollback)
      shift
      local target="${1:-}"
      case "$target" in
        backend|ai)
          rollback_backend_or_ai "$target"
          ;;
        admin|h5)
          rollback_static "$target"
          ;;
        *)
          usage
          exit 1
          ;;
      esac
      ;;
    status)
      show_status
      ;;
    *)
      usage
      exit 1
      ;;
  esac
}

main "$@"
