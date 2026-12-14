package com.safisave.app.engine;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;

import org.junit.Test;

public class ArgTokenizerTest {
    @Test
    public void quotesAndEscapes() {
        assertEquals(Arrays.asList("-f", "bv*+ba", "--merge-output-format", "mkv", "-o", "%(title)s [x].%(ext)s", "a b"),
                ArgTokenizer.tokenize("-f \"bv*+ba\"  --merge-output-format mkv -o '%(title)s [x].%(ext)s' a\\ b"));
        assertEquals(Arrays.asList("--x", ""), ArgTokenizer.tokenize("--x \"\""));
        assertEquals(0, ArgTokenizer.tokenize("   ").size());
    }
}
