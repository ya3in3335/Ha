package com.safisave.app.engine;

import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;

/**
 * YoutubeDL.destroyProcessById() only kills the Python process; the ffmpeg / aria2c children it
 * spawned would keep running and keep writing. Every job works inside its own directory, and every
 * child's command line contains that path, so we find them in /proc (our own uid is visible) and kill them.
 */
public final class ProcessKiller {
    private ProcessKiller() {}

    public static int killByMarker(String marker) {
        int killed = 0;
        int self = android.os.Process.myPid();
        File[] procs = new File("/proc").listFiles();
        if (procs == null) return 0;
        for (File p : procs) {
            String name = p.getName();
            if (!isNumeric(name)) continue;
            int pid = Integer.parseInt(name);
            if (pid == self) continue;
            String cmd = readCmdline(new File(p, "cmdline"));
            if (cmd != null && cmd.contains(marker)) {
                try {
                    android.os.Process.killProcess(pid); // SIGKILL; allowed for processes of our uid
                    killed++;
                } catch (Throwable t) {
                    Log.w("ProcessKiller", "kill " + pid + " failed", t);
                }
            }
        }
        return killed;
    }

    private static boolean isNumeric(String s) {
        if (s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) if (!Character.isDigit(s.charAt(i))) return false;
        return true;
    }

    private static String readCmdline(File f) {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[8192];
            int n = in.read(buf);
            if (n <= 0) return null;
            for (int i = 0; i < n; i++) if (buf[i] == 0) buf[i] = ' ';
            return new String(buf, 0, n, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }
}
