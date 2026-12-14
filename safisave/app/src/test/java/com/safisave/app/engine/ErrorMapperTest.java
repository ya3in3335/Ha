package com.safisave.app.engine;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ErrorMapperTest {
    @Test
    public void classifies() {
        assertEquals(ErrorMapper.PRIVATE, ErrorMapper.classify("ERROR: [youtube] x: Private video. Sign in if you've been granted access"));
        assertEquals(ErrorMapper.GEO, ErrorMapper.classify("ERROR: [youtube] x: The uploader has not made this video available in your country"));
        assertEquals(ErrorMapper.LOGIN, ErrorMapper.classify("ERROR: [youtube] x: Sign in to confirm your age. This video may be inappropriate"));
        assertEquals(ErrorMapper.LOGIN, ErrorMapper.classify("ERROR: [Instagram] x: Requested content is not available, rate-limit reached or login required. Use --cookies"));
        assertEquals(ErrorMapper.UNSUPPORTED, ErrorMapper.classify("ERROR: Unsupported URL: https://example.com/"));
        assertEquals(ErrorMapper.STORAGE, ErrorMapper.classify("OSError: [Errno 28] No space left on device"));
        assertEquals(ErrorMapper.NETWORK, ErrorMapper.classify("ERROR: [generic] Unable to download webpage: <urlopen error [Errno 7] No address associated with hostname>"));
        assertEquals(ErrorMapper.THUMBNAIL, ErrorMapper.classify("ERROR: Postprocessing: Supported filetypes for thumbnail embedding are: mp3, mkv/mka, ogg/opus/flac, m4a/mp4/m4v/mov (EmbedThumbnail)"));
        assertEquals(ErrorMapper.UNAVAILABLE, ErrorMapper.classify("ERROR: [youtube] x: Video unavailable"));
        assertEquals("boom", ErrorMapper.lastErrorLine("WARNING: a\nERROR: boom\n"));
    }
}
