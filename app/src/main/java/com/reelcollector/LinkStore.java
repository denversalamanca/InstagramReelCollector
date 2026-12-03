package com.reelcollector;

import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

final class LinkStore {
    private static final String FILE = "links.txt";
    private LinkStore() {}

    static synchronized List<String> all(Context c) {
        List<String> out = new ArrayList<>();
        File f = new File(c.getFilesDir(), FILE);
        if (!f.exists()) return out;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) if (!line.trim().isEmpty()) out.add(line.trim());
        } catch (IOException ignored) {}
        return out;
    }

    /** 1 = added, 0 = duplicate, -1 = error */
    static synchronized int add(Context c, String url) {
        if (all(c).contains(url)) return 0;
        try (FileOutputStream o = new FileOutputStream(new File(c.getFilesDir(), FILE), true)) {
            o.write((url + "\n").getBytes(StandardCharsets.UTF_8));
            return 1;
        } catch (IOException e) { return -1; }
    }

    static synchronized void clear(Context c) {
        new File(c.getFilesDir(), FILE).delete();
    }

    static String joined(Context c) {
        StringBuilder sb = new StringBuilder();
        for (String s : all(c)) sb.append(s).append("\n");
        return sb.toString();
    }
}
