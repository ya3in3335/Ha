package com.safisave.app.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;

import org.json.JSONObject;
import org.junit.Test;

public class InfoParserTest {
    private static String resource(String name) {
        InputStream in = InfoParserTest.class.getClassLoader().getResourceAsStream(name);
        try (Scanner s = new Scanner(in, StandardCharsets.UTF_8.name()).useDelimiter("\\A")) {
            return s.next();
        }
    }

    /** Real yt-dlp --dump-single-json output for a DASH stream with separate video and audio tracks. */
    @Test
    public void dashFormatsBestFirst() throws Exception {
        MediaInfo info = InfoFetcher.parse("u", new JSONObject(resource("info_dash.json")));
        assertFalse(info.isPlaylist);
        assertEquals(10, info.videoFormats.size());
        assertEquals(1, info.audioFormats.size());
        FormatOption best = info.bestVideo();
        assertEquals(2160, best.height);
        assertEquals("H.264", FormatOption.prettyCodec(best.vcodec));
        assertFalse(best.hasAudio());
        assertEquals("4K · 2160p", best.resolutionLabel());
        assertEquals(180, info.videoFormats.get(info.videoFormats.size() - 1).height);
        assertEquals("AAC", FormatOption.prettyCodec(info.bestAudio().acodec));
        assertEquals("DASH manifests carry no duration", 0, info.durationSec);
        assertTrue("size from bitrate x duration", best.estimatedSize(info.bestAudio(), 634) > 1_000_000_000L);
    }

    @Test
    public void playlistAndSubtitles() throws Exception {
        String pl = "{\"_type\":\"playlist\",\"title\":\"Mix\",\"uploader\":\"Me\",\"entries\":["
                + "{\"url\":\"https://www.youtube.com/watch?v=a\",\"title\":\"A\",\"duration\":61},"
                + "{\"url\":\"https://www.youtube.com/watch?v=b\",\"title\":\"B\",\"thumbnails\":[{\"url\":\"t1\"},{\"url\":\"t2\"}]}]}";
        MediaInfo info = InfoFetcher.parse("u", new JSONObject(pl));
        assertTrue(info.isPlaylist);
        assertEquals(2, info.entries.size());
        assertEquals("t2", info.entries.get(1).thumbnail);
        assertEquals("t2", info.thumbnail);

        String v = "{\"title\":\"T\",\"formats\":[{\"format_id\":\"18\",\"vcodec\":\"avc1.42001E\",\"acodec\":\"mp4a.40.2\",\"height\":360,\"width\":640}],"
                + "\"subtitles\":{\"ar\":[{\"ext\":\"vtt\",\"name\":\"Arabic\"}],\"live_chat\":[{}]},"
                + "\"automatic_captions\":{\"en-orig\":[{\"ext\":\"vtt\",\"name\":\"English (Original)\"}],\"fr\":[{\"ext\":\"vtt\"}]}}";
        MediaInfo vi = InfoFetcher.parse("u", new JSONObject(v));
        assertEquals(2, vi.subtitles.size());
        assertEquals("ar", vi.subtitles.get(0).lang);
        assertEquals("en", vi.subtitles.get(1).lang);
        assertTrue(vi.subtitles.get(1).automatic);
        assertTrue(vi.bestVideo().hasAudio());
    }
}
