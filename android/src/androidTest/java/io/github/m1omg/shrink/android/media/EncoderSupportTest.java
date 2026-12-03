package io.github.m1omg.shrink.android.media;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class EncoderSupportTest {

    @Test
    public void recognisesMediaTekChipsAndEncoders() {
        assertTrue(EncoderSupport.isMediaTekName("MediaTek"));
        assertTrue(EncoderSupport.isMediaTekName("Mediatek"));
        assertTrue(EncoderSupport.isMediaTekName("mt6789"));
        assertTrue(EncoderSupport.isMediaTekName("MT6877V/ZA"));
        assertFalse(EncoderSupport.isMediaTekName("QTI"));
        assertFalse(EncoderSupport.isMediaTekName("SM8550"));
        assertFalse(EncoderSupport.isMediaTekName("ranchu"));
        assertFalse(EncoderSupport.isMediaTekName(null));
        assertTrue(EncoderSupport.isMediaTekCodec("c2.mtk.avc.encoder"));
        assertTrue(EncoderSupport.isMediaTekCodec("OMX.MTK.VIDEO.ENCODER.AVC"));
        assertFalse(EncoderSupport.isMediaTekCodec("c2.qti.avc.encoder"));
        assertFalse(EncoderSupport.isMediaTekCodec("c2.android.avc.encoder"));
    }

    @Test
    public void neverAsksForConstantBitrateOnMediaTek() {
        assertFalse(EncoderSupport.isMediaTek() && EncoderSupport.constantBitrateAdvisable("video/avc"));
        assertFalse(EncoderSupport.isMediaTek() && EncoderSupport.constantBitrateAdvisable("video/hevc"));
    }
}
