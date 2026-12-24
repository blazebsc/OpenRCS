// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.transport.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;
import org.openrcs.model.Attachment;

import java.util.List;

public class MmsComposerTest {

    private static Attachment photo(long sizeBytes) {
        return new Attachment("content://media/external/images/1",
                "image/jpeg", sizeBytes, "DCIM/my photo.jpg");
    }

    @Test
    public void textOnlyHasSmilAndTextParts() {
        MmsComposer.Composition composition =
                MmsComposer.compose("hello", null, MmsComposer.DEFAULT_MAX_BYTES);
        List<MmsComposer.Part> parts = composition.parts();
        assertEquals(2, parts.size());
        assertEquals("application/smil", parts.get(0).contentType());
        assertEquals("smil", parts.get(0).name());
        assertTrue(parts.get(0).text().contains("<smil>"));
        assertTrue(parts.get(0).text().contains("src=\"text\""));
        assertEquals("text/plain", parts.get(1).contentType());
        assertEquals("text", parts.get(1).name());
        assertEquals(MmsComposer.CHARSET_UTF8, parts.get(1).charset());
        assertEquals("hello", parts.get(1).text());
        assertNull(parts.get(1).attachment());
    }

    @Test
    public void textAndAttachmentSanitizesName() {
        MmsComposer.Composition composition =
                MmsComposer.compose("hi", photo(1234L), MmsComposer.DEFAULT_MAX_BYTES);
        List<MmsComposer.Part> parts = composition.parts();
        assertEquals(3, parts.size());
        MmsComposer.Part media = parts.get(2);
        assertEquals("image/jpeg", media.contentType());
        assertEquals("my_photo.jpg", media.name());
        assertNotNull(media.attachment());
        assertNull(media.text());
        assertTrue(parts.get(0).text().contains("src=\"my_photo.jpg\""));
        assertTrue(composition.totalBytes() >= 1234L);
    }

    @Test
    public void attachmentOnlyHasNoTextPart() {
        MmsComposer.Composition composition =
                MmsComposer.compose(null, photo(10L), MmsComposer.DEFAULT_MAX_BYTES);
        assertEquals(2, composition.parts().size());
        assertEquals("image/jpeg", composition.parts().get(1).contentType());
    }

    @Test
    public void emptyMessageRejected() {
        try {
            MmsComposer.compose("", null, MmsComposer.DEFAULT_MAX_BYTES);
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("empty"));
        }
    }

    @Test
    public void overSizeRejected() {
        try {
            MmsComposer.compose(null, photo(5000L), 1000L);
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("too large"));
        }
    }
}
