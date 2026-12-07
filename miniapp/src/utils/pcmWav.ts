/**
 * 将内存 PCM 16bit 小端分片封装为标准 RIFF/WAVE 内存字节（不依赖浏览器 Blob/window）
 *
 * @param chunks     PCM 音频分片数组
 * @param sampleRate 采样率（默认 16000Hz）
 * @param channels   声道数（默认单声道 1）
 * @param bitDepth   采样位深（默认 16bit）
 * @returns 完整 WAV 内存字节缓冲区
 */
export function encodePcmChunksToWav(
  chunks: ArrayBuffer[],
  sampleRate = 16000,
  channels = 1,
  bitDepth = 16,
): ArrayBuffer {
  let pcmByteLength = 0
  for (let i = 0; i < chunks.length; i += 1) {
    pcmByteLength += chunks[i].byteLength
  }

  const totalBytes = 44 + pcmByteLength
  const buffer = new ArrayBuffer(totalBytes)
  const view = new DataView(buffer)
  const blockAlign = (channels * bitDepth) / 8
  const byteRate = sampleRate * blockAlign

  writeAscii(view, 0, 'RIFF')
  view.setUint32(4, 36 + pcmByteLength, true)
  writeAscii(view, 8, 'WAVE')
  writeAscii(view, 12, 'fmt ')
  view.setUint32(16, 16, true)
  view.setUint16(20, 1, true)
  view.setUint16(22, channels, true)
  view.setUint32(24, sampleRate, true)
  view.setUint32(28, byteRate, true)
  view.setUint16(32, blockAlign, true)
  view.setUint16(34, bitDepth, true)
  writeAscii(view, 36, 'data')
  view.setUint32(40, pcmByteLength, true)

  const targetBytes = new Uint8Array(buffer)
  let offset = 44
  for (let i = 0; i < chunks.length; i += 1) {
    const part = new Uint8Array(chunks[i])
    targetBytes.set(part, offset)
    offset += part.byteLength
  }
  return buffer
}

function writeAscii(view: DataView, offset: number, text: string): void {
  for (let i = 0; i < text.length; i += 1) {
    view.setUint8(offset + i, text.charCodeAt(i))
  }
}
