package com.hypereffects.app.root;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;

/** Runs commands through `su -c`. Root is the only privilege path (no Shizuku, no ADB). */
public final class RootShell {

    public static final class Result {
        public final int code;
        public final String out;

        Result(int code, String out) {
            this.code = code;
            this.out = out;
        }

        public boolean ok() {
            return code == 0;
        }
    }

    private static volatile Boolean rootOk;

    private RootShell() {}

    /** True only when su grants uid 0. Cached until resetCache(). */
    public static boolean hasRoot() {
        Boolean cached = rootOk;
        if (cached != null) return cached;
        Result r = run("id -u");
        boolean ok = r.ok() && r.out.trim().equals("0");
        rootOk = ok;
        return ok;
    }

    public static void resetCache() {
        rootOk = null;
    }

    public static Result run(String cmd) {
        Process p = null;
        try {
            p = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
            p.getOutputStream().close();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
            }
            if (!p.waitFor(20, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return new Result(-2, sb.toString());
            }
            return new Result(p.exitValue(), sb.toString());
        } catch (IOException e) {
            return new Result(-1, String.valueOf(e.getMessage()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Result(-3, "interrupted");
        }
    }

    /** Trimmed stdout, or empty string on failure. */
    public static String out(String cmd) {
        Result r = run(cmd);
        return r.ok() ? r.out.trim() : "";
    }
}
