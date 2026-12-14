package com.safisave.app.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.safisave.app.data.DownloadEntity;
import com.yausername.youtubedl_android.YoutubeDLRequest;

import java.io.File;
import java.io.FileWriter;
import java.util.List;

import org.junit.Test;

/**
 * Builds the real command line for every preset. The commands are also written to
 * build/engine-commands/ so scripts/engine-e2e.sh can run them with desktop yt-dlp + ffmpeg.
 */
public class RequestFactoryTest {
    static final String URL = System.getProperty("safisave.e2eUrl", "https://dash.akamaized.net/akamai/bbb_30fps/bbb_30fps.mpd");

    private static DownloadEntity job(Preset p) {
        DownloadEntity e = new DownloadEntity();
        e.url = URL;
        e.presetKey = p.key;
        e.audioOnly = p.audio;
        e.container = p.container;
        return e;
    }

    private static List<String> cmd(DownloadEntity e, RequestFactory.Options o, boolean thumb) throws Exception {
        File dir = new File("build/engine-e2e/" + e.presetKey);
        YoutubeDLRequest r = RequestFactory.build(e, dir, o, thumb);
        List<String> c = r.buildCommand();
        File out = new File("build/engine-commands/" + e.presetKey + ".args");
        //noinspection ResultOfMethodCallIgnored
        out.getParentFile().mkdirs();
        try (FileWriter w = new FileWriter(out)) {
            for (String s : c) w.write(s + "\n");
        }
        return c;
    }

    private static String after(List<String> c, String flag) {
        int i = c.indexOf(flag);
        return i >= 0 && i + 1 < c.size() ? c.get(i + 1) : null;
    }

    @Test
    public void originalIsBestVideoPlusBestAudioIntoMkvWithoutReencode() throws Exception {
        List<String> c = cmd(job(Preset.ORIGINAL), new RequestFactory.Options(), true);
        assertEquals("bv*+ba/b", after(c, "-f"));
        assertEquals("mkv", after(c, "--merge-output-format"));
        assertTrue(c.contains("--embed-thumbnail"));
        assertTrue(c.contains("--embed-metadata"));
        assertTrue(c.contains("--embed-subs"));
        assertTrue(c.contains("--embed-chapters"));
        assertEquals("8", after(c, "--concurrent-fragments"));
        // Nothing that would re-encode.
        assertFalse(c.contains("--recode-video"));
        assertFalse(c.contains("--postprocessor-args"));
        assertEquals(URL, c.get(c.size() - 1));
    }

    @Test
    public void everyPreset() throws Exception {
        assertEquals("bv*[vcodec^=avc1]+ba[ext=m4a]/b[ext=mp4]/b", after(cmd(job(Preset.BEST_MP4), new RequestFactory.Options(), true), "-f"));
        assertEquals("bv*[height<=1080]+ba/b[height<=1080]", after(cmd(job(Preset.P1080), new RequestFactory.Options(), true), "-f"));
        cmd(job(Preset.P720), new RequestFactory.Options(), true);
        cmd(job(Preset.P480), new RequestFactory.Options(), true);
        List<String> audio = cmd(job(Preset.AUDIO_ORIGINAL), new RequestFactory.Options(), true);
        assertTrue(audio.contains("-x"));
        assertFalse("original audio is never converted", audio.contains("--audio-format"));
        assertFalse(audio.contains("--embed-subs"));
        List<String> mp3 = cmd(job(Preset.AUDIO_MP3), new RequestFactory.Options(), true);
        assertEquals("mp3", after(mp3, "--audio-format"));
        assertEquals("0", after(mp3, "--audio-quality"));
    }

    @Test
    public void optionsAndSpecificFormat() throws Exception {
        RequestFactory.Options o = new RequestFactory.Options();
        o.cookiesPath = "/data/cookies.txt";
        o.aria2c = true;
        o.sponsorBlock = true;
        DownloadEntity e = job(Preset.ORIGINAL);
        e.presetKey = "format";
        e.formatSelector = "401+ba/401";
        e.container = "mp4";
        e.subLangs = "ar,en-orig";
        List<String> c = RequestFactory.build(e, new File("x"), o, false).buildCommand();
        assertEquals("401+ba/401", after(c, "-f"));
        assertEquals("mp4", after(c, "--merge-output-format"));
        assertEquals("/data/cookies.txt", after(c, "--cookies"));
        assertEquals("libaria2c.so", after(c, "--downloader"));
        assertEquals("sponsor,selfpromo", after(c, "--sponsorblock-remove"));
        assertEquals("ar,en-orig", after(c, "--sub-langs"));
        assertFalse(c.contains("--embed-thumbnail"));
        assertTrue(RequestFactory.expectsTwoStreams(e));
    }

    @Test
    public void customCommandKeepsUserOutput() throws Exception {
        DownloadEntity e = new DownloadEntity();
        e.url = URL;
        e.presetKey = "custom";
        e.extraArgs = "-f \"bv*[height<=360]+ba\" -o '%(id)s.%(ext)s'";
        List<String> c = RequestFactory.build(e, new File("x"), new RequestFactory.Options(), true).buildCommand();
        assertEquals("bv*[height<=360]+ba", after(c, "-f"));
        assertEquals("%(id)s.%(ext)s", after(c, "-o"));
        assertEquals(1, c.stream().filter("-o"::equals).count());
    }
}
