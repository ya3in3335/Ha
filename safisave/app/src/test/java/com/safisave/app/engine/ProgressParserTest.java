package com.safisave.app.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ProgressParserTest {
    @Test
    public void twoStreamsMapOntoOneMonotonicBar() {
        ProgressParser p = new ProgressParser(true);
        p.feed("[download] Destination: job/x [id].f401.mp4");
        assertEquals(Progress.PHASE_VIDEO, p.current().phase);
        assertTrue(p.feed("[download]  50.0% of ~  100.00MiB at    2.00MiB/s ETA 00:25 (frag 3/20)"));
        assertEquals(0.425f, p.current().fraction, 0.001f);
        assertEquals(100L * 1024 * 1024, p.current().totalBytes);
        assertEquals(2.0 * 1024 * 1024, p.current().speedBytesPerSec, 1);
        assertEquals(25, p.current().etaSec);
        p.feed("[download] 100% of  100.00MiB in 00:00:50 at 2.00MiB/s");
        assertEquals(0.85f, p.current().fraction, 0.001f);

        p.feed("[download] Destination: job/x [id].f251.webm");
        assertEquals(Progress.PHASE_AUDIO, p.current().phase);
        p.feed("[download]   0.0% of    5.00MiB at  Unknown B/s ETA Unknown");
        assertEquals("never goes backwards", 0.85f, p.current().fraction, 0.001f);
        p.feed("[download] 100% of    5.00MiB in 00:00:01 at 5.00MiB/s");
        assertEquals(0.97f, p.current().fraction, 0.001f);

        p.feed("[Merger] Merging formats into \"job/x [id].mkv\"");
        assertEquals(Progress.PHASE_MERGING, p.current().phase);
        p.feed("[EmbedThumbnail] ffmpeg: Adding thumbnail to \"job/x [id].mkv\"");
        assertEquals(Progress.PHASE_POST, p.current().phase);
    }

    @Test
    public void aria2cSummaryLines() {
        ProgressParser p = new ProgressParser(false);
        assertTrue(p.feed("[#2089b0 400KiB/33MiB(1%) CN:16 DL:115KiB ETA:4m4s]"));
        assertEquals(Progress.PHASE_DOWNLOAD, p.current().phase);
        assertEquals(244, p.current().etaSec);
        assertEquals(115 * 1024, p.current().speedBytesPerSec, 1);
        assertEquals(33L * 1024 * 1024, p.current().totalBytes);
    }

    @Test
    public void ignoresNoise() {
        ProgressParser p = new ProgressParser(false);
        assertTrue(!p.feed("[youtube] abc: Downloading webpage"));
        assertEquals(-1f, p.current().fraction, 0f);
    }

    @Test
    public void sizes() {
        assertEquals(1536, ProgressParser.parseSize("1.5KiB"));
        assertEquals(2_000_000, ProgressParser.parseSize("2MB"));
        assertEquals(12, ProgressParser.parseSize("12B"));
    }
}
