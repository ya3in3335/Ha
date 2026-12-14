package com.safisave.app.engine;

import java.util.ArrayList;
import java.util.List;

/** Splits a raw command line into arguments, honouring single/double quotes and backslash escapes. */
public final class ArgTokenizer {
    private ArgTokenizer() {}

    public static List<String> tokenize(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        StringBuilder cur = new StringBuilder();
        boolean inSingle = false, inDouble = false, hasToken = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\\' && !inSingle && i + 1 < raw.length()) {
                cur.append(raw.charAt(++i));
                hasToken = true;
            } else if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
                hasToken = true;
            } else if (c == '"' && !inSingle) {
                inDouble = !inDouble;
                hasToken = true;
            } else if (Character.isWhitespace(c) && !inSingle && !inDouble) {
                if (hasToken) {
                    out.add(cur.toString());
                    cur.setLength(0);
                    hasToken = false;
                }
            } else {
                cur.append(c);
                hasToken = true;
            }
        }
        if (hasToken) out.add(cur.toString());
        return out;
    }
}
