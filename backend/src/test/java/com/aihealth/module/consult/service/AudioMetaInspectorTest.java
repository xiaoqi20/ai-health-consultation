package com.aihealth.module.consult.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aihealth.common.exception.BusinessException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 语音音频头解析与内存校验测试
 *
 * @author xiaoqi
 * @date 2026-12-07
 */
class AudioMetaInspectorTest {

    private final AudioMetaInspector inspector = new AudioMetaInspector();

    @Test
    @DisplayName("合法 WAV 音频应解析真实时长并放行，超过 62 秒的 WAV 应拦截")
    void shouldInspectWavDurationAndRejectOversizedDuration() {
        byte[] twoSecWav = buildWavHeaderOnlyWithDataLen(32000, 64000);
        AudioMetaInspector.InspectedAudio ok = inspector.inspect(twoSecWav, "voice.wav", 2);
        assertThat(ok.format()).isEqualTo("wav");
        assertThat(ok.durationSec()).isEqualTo(2);

        // 构造一个宣称 10s 但真实头时长达 65s 的 WAV（byteRate=32000, dataSize=2080000）
        byte[] fakeShortWav = buildWavHeaderOnlyWithDataLen(32000, 65 * 32000);
        assertThatThrownBy(() -> inspector.inspect(fakeShortWav, "voice.wav", 10))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不能超过 60 秒");
    }

    @Test
    @DisplayName("伪造扩展名或非法魔数及超过 5MB 的音频应直接拦截")
    void shouldRejectBadMagicAndLargeFile() {
        byte[] fakeWav = new byte[] {'P', 'K', 0x03, 0x04, 0, 0, 0, 0, 0, 0, 0, 0};
        assertThatThrownBy(() -> inspector.inspect(fakeWav, "evil.wav", 2))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("音频文件头");

        byte[] tooLarge = new byte[(int) AudioMetaInspector.MAX_AUDIO_SIZE_BYTES + 1];
        assertThatThrownBy(() -> inspector.inspect(tooLarge, "voice.wav", 2))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("5MB");
    }

    private byte[] buildWavHeaderOnlyWithDataLen(int byteRate, int dataSize) {
        byte[] wav = new byte[44 + dataSize];
        ByteBuffer buf = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        buf.put(new byte[] {'R', 'I', 'F', 'F'});
        buf.putInt(36 + dataSize);
        buf.put(new byte[] {'W', 'A', 'V', 'E', 'f', 'm', 't', ' '});
        buf.putInt(16);
        buf.putShort((short) 1);
        buf.putShort((short) 1);
        buf.putInt(16000);
        buf.putInt(byteRate);
        buf.putShort((short) 2);
        buf.putShort((short) 16);
        buf.put(new byte[] {'d', 'a', 't', 'a'});
        buf.putInt(dataSize);
        return wav;
    }
}
