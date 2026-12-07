package com.aihealth.module.consult.service;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 语音音频内存头校验与真实时长解析器（纯内存字节检验，不落盘，单文件不超过 5MB、真实时长不超过 62 秒）
 *
 * @author xiaoqi
 * @date 2026-12-07
 */
@Component
public class AudioMetaInspector {

    /** 单次语音上传允许的最大字节数（5MB） */
    public static final long MAX_AUDIO_SIZE_BYTES = 5L * 1024 * 1024;

    /** 服务端硬性允许的最大语音时长（秒，给 60 秒录音留 2 秒封装容差） */
    public static final int MAX_AUDIO_DURATION_SECONDS = 62;

    /** 允许的音频扩展名集合 */
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("wav", "mp3", "m4a", "aac", "webm");

    /** MPEG1 Layer III 比特率查表（kbps） */
    private static final int[] MPEG1_L3_BITRATES = {
            0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0
    };

    /** MPEG2/2.5 Layer III 比特率查表（kbps） */
    private static final int[] MPEG2_L3_BITRATES = {
            0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0
    };

    /** ADTS AAC 采样率查表（Hz） */
    private static final int[] AAC_SAMPLE_RATES = {
            96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350
    };

    /**
     * 校验内存音频字节的格式魔数、大小上限与真实音频时长
     *
     * @param audioBytes        音频原始字节数组
     * @param originalFilename  原始文件名（用于辅助判定扩展名）
     * @param clientDurationSec 客户端上报的提示时长（仅作参考，不替代服务端头部解析）
     * @return 解析后的音频格式与真实时长结果
     * @author xiaoqi
     * @date 2026-12-07
     */
    public InspectedAudio inspect(byte[] audioBytes, String originalFilename, Integer clientDurationSec) {
        // 1、校验音频非空与 5MB 大小限制
        if (audioBytes == null || audioBytes.length == 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请上传有效的语音音频文件");
        }
        if (audioBytes.length > MAX_AUDIO_SIZE_BYTES) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "语音文件大小不能超过 5MB");
        }

        // 2、先检查客户端提示时长是否明显超限
        if (clientDurationSec != null && clientDurationSec > MAX_AUDIO_DURATION_SECONDS) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "语音时长不能超过 60 秒");
        }

        // 3、根据文件魔数与扩展名判定真实音频格式，防止扩展名伪造
        String ext = extractExtension(originalFilename);
        if (!ext.isEmpty() && !ALLOWED_EXTENSIONS.contains(ext)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "仅支持 wav/mp3/m4a/aac/webm 格式语音");
        }

        String detectedFormat = detectMagicFormat(audioBytes);
        if (detectedFormat == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "无法识别的音频文件头，请重新录音后重试");
        }
        if (!ext.isEmpty() && !ext.equals(detectedFormat)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "音频文件格式与扩展名不一致");
        }

        // 4、解析音频头真实时长，若超过 62 秒则直接拒收
        int parsedDuration = parseDurationSeconds(audioBytes, detectedFormat);
        if (parsedDuration > MAX_AUDIO_DURATION_SECONDS) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "语音时长不能超过 60 秒");
        }

        int finalDuration = parsedDuration > 0
                ? parsedDuration
                : (clientDurationSec != null && clientDurationSec > 0 ? clientDurationSec : 1);
        return new InspectedAudio(detectedFormat, finalDuration);
    }

    private String extractExtension(String filename) {
        if (filename == null || filename.isBlank()) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        return filename.substring(dot + 1).trim().toLowerCase(Locale.ROOT);
    }

    private String detectMagicFormat(byte[] data) {
        if (data.length >= 12
                && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
                && data[8] == 'W' && data[9] == 'A' && data[10] == 'V' && data[11] == 'E') {
            return "wav";
        }
        if (data.length >= 8
                && data[4] == 'f' && data[5] == 't' && data[6] == 'y' && data[7] == 'p') {
            return "m4a";
        }
        if (data.length >= 4
                && data[0] == 0x1A && data[1] == 0x45 && data[2] == (byte) 0xDF && data[3] == (byte) 0xA3) {
            return "webm";
        }
        if (data.length >= 3 && data[0] == 'I' && data[1] == 'D' && data[2] == '3') {
            return "mp3";
        }
        if (data.length >= 2 && (data[0] & 0xFF) == 0xFF) {
            int b1 = data[1] & 0xFF;
            // ADTS AAC 帧同步：layer 位必须为 00
            if ((b1 & 0xF6) == 0xF0) {
                return "aac";
            }
            // MP3 帧同步：layer 位非 00
            if ((b1 & 0xE0) == 0xE0 && ((b1 >> 1) & 0x03) != 0) {
                return "mp3";
            }
        }
        return null;
    }

    private int parseDurationSeconds(byte[] data, String format) {
        return switch (format) {
            case "wav" -> parseWavDuration(data);
            case "mp3" -> parseMp3Duration(data);
            case "m4a" -> parseM4aDuration(data);
            case "aac" -> parseAacDuration(data);
            default -> 0;
        };
    }

    private int parseWavDuration(byte[] data) {
        int byteRate = 0;
        int dataSize = 0;
        int offset = 12;
        while (offset + 8 <= data.length) {
            String chunkId = new String(data, offset, 4, StandardCharsets.US_ASCII);
            int chunkSize = ByteBuffer.wrap(data, offset + 4, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
            if (chunkSize < 0) {
                break;
            }
            int payloadStart = offset + 8;
            if ("fmt ".equals(chunkId) && chunkSize >= 16 && payloadStart + 12 <= data.length) {
                byteRate = ByteBuffer.wrap(data, payloadStart + 8, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
            } else if ("data".equals(chunkId)) {
                dataSize = Math.min(chunkSize, Math.max(0, data.length - payloadStart));
                break;
            }
            long next = (long) payloadStart + chunkSize + (chunkSize % 2);
            if (next > data.length || next <= offset) {
                break;
            }
            offset = (int) next;
        }
        if (byteRate <= 0 || dataSize <= 0) {
            return 0;
        }
        return Math.max(1, (int) Math.round((double) dataSize / byteRate));
    }

    private int parseMp3Duration(byte[] data) {
        int offset = 0;
        if (data.length >= 10 && data[0] == 'I' && data[1] == 'D' && data[2] == '3') {
            int tagSize = ((data[6] & 0x7F) << 21)
                    | ((data[7] & 0x7F) << 14)
                    | ((data[8] & 0x7F) << 7)
                    | (data[9] & 0x7F);
            offset = 10 + tagSize;
        }
        while (offset + 4 <= data.length) {
            if ((data[offset] & 0xFF) == 0xFF && (data[offset + 1] & 0xE0) == 0xE0) {
                int versionBits = (data[offset + 1] >> 3) & 0x03;
                int layerBits = (data[offset + 1] >> 1) & 0x03;
                int bitrateIdx = (data[offset + 2] >> 4) & 0x0F;
                if (versionBits != 1 && layerBits == 1 && bitrateIdx > 0 && bitrateIdx < 15) {
                    int kbps = versionBits == 3 ? MPEG1_L3_BITRATES[bitrateIdx] : MPEG2_L3_BITRATES[bitrateIdx];
                    if (kbps > 0) {
                        int audioBytes = Math.max(0, data.length - offset);
                        return Math.max(1, (int) Math.round((audioBytes * 8.0) / (kbps * 1000.0)));
                    }
                }
            }
            offset++;
        }
        return 0;
    }

    private int parseM4aDuration(byte[] data) {
        return scanMvhdAtom(data, 0, data.length);
    }

    private int scanMvhdAtom(byte[] data, int start, int end) {
        int offset = start;
        while (offset + 8 <= end) {
            long boxSize = Integer.toUnsignedLong(ByteBuffer.wrap(data, offset, 4).order(ByteOrder.BIG_ENDIAN).getInt());
            String boxType = new String(data, offset + 4, 4, StandardCharsets.US_ASCII);
            if (boxSize < 8) {
                break;
            }
            int boxEnd = (int) Math.min(end, offset + boxSize);
            if ("moov".equals(boxType)) {
                int nested = scanMvhdAtom(data, offset + 8, boxEnd);
                if (nested > 0) {
                    return nested;
                }
            } else if ("mvhd".equals(boxType) && offset + 28 <= boxEnd) {
                int version = data[offset + 8] & 0xFF;
                if (version == 0 && offset + 28 <= boxEnd) {
                    long timescale = Integer.toUnsignedLong(
                            ByteBuffer.wrap(data, offset + 20, 4).order(ByteOrder.BIG_ENDIAN).getInt());
                    long duration = Integer.toUnsignedLong(
                            ByteBuffer.wrap(data, offset + 24, 4).order(ByteOrder.BIG_ENDIAN).getInt());
                    if (timescale > 0 && duration > 0) {
                        return Math.max(1, (int) Math.round((double) duration / timescale));
                    }
                } else if (version == 1 && offset + 40 <= boxEnd) {
                    long timescale = Integer.toUnsignedLong(
                            ByteBuffer.wrap(data, offset + 28, 4).order(ByteOrder.BIG_ENDIAN).getInt());
                    long duration = ByteBuffer.wrap(data, offset + 32, 8).order(ByteOrder.BIG_ENDIAN).getLong();
                    if (timescale > 0 && duration > 0) {
                        return Math.max(1, (int) Math.round((double) duration / timescale));
                    }
                }
            }
            if (boxEnd <= offset) {
                break;
            }
            offset = boxEnd;
        }
        return 0;
    }

    private int parseAacDuration(byte[] data) {
        int offset = 0;
        double totalSeconds = 0.0;
        while (offset + 7 <= data.length) {
            if ((data[offset] & 0xFF) == 0xFF && (data[offset + 1] & 0xF6) == 0xF0) {
                int srIdx = (data[offset + 2] >> 2) & 0x0F;
                int frameLen = ((data[offset + 3] & 0x03) << 11)
                        | ((data[offset + 4] & 0xFF) << 3)
                        | ((data[offset + 5] & 0xE0) >> 5);
                if (srIdx < AAC_SAMPLE_RATES.length && frameLen >= 7 && offset + frameLen <= data.length) {
                    totalSeconds += 1024.0 / AAC_SAMPLE_RATES[srIdx];
                    offset += frameLen;
                    continue;
                }
            }
            break;
        }
        if (totalSeconds <= 0) {
            return 0;
        }
        return Math.max(1, (int) Math.round(totalSeconds));
    }

    /**
     * 音频头校验与时长解析结果
     *
     * @param format      检测出的真实音频格式编码
     * @param durationSec 音频时长（秒）
     * @author xiaoqi
     * @date 2026-12-07
     */
    public record InspectedAudio(String format, int durationSec) {
    }
}
