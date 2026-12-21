package app.easygurdy;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The voice menu in Java must match the presets compiled into the C++ synth. */
public class SoundListTest {
    @Test
    public void javaVoicesMatchNativePresets() throws Exception {
        String src = new String(Files.readAllBytes(Paths.get("src/main/cpp/gurdy_presets.h")), StandardCharsets.UTF_8);
        // each preset: {"Name", ...\n  {...}, {...}, {...}, dry,\n  bow, drive, out, buzz, ...
        Matcher m = Pattern.compile("\\{\"(\\w+)\",[^\\n]*\\n[^\\n]*\\n\\s*([-\\d.f]+),\\s*([-\\d.f]+),\\s*([-\\d.f]+),\\s*([-\\d.f]+),")
                .matcher(src);
        List<String> names = new ArrayList<>();
        List<Boolean> buzz = new ArrayList<>();
        while (m.find()) {
            names.add(m.group(1));
            buzz.add(Float.parseFloat(m.group(5).replace("f", "")) > 0);
        }
        assertArrayEquals(GurdyView.SOUND_NAMES, names.toArray(new String[0]));
        assertEquals(GurdyView.SOUND_BUZZES.length, buzz.size());
        for (int i = 0; i < buzz.size(); i++)
            assertEquals(names.get(i) + " buzz", GurdyView.SOUND_BUZZES[i], buzz.get(i));
    }
}
