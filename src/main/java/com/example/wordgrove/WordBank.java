package com.example.wordgrove;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class WordBank {
    public static final int LEVEL_CET4 = 4;
    public static final int LEVEL_CET6 = 6;
    public static final int LEVEL_MIXED = 0;

    private final List<Word> cet4 = new ArrayList<>();
    private final List<Word> cet6 = new ArrayList<>();
    private final List<Word> mixed = new ArrayList<>();

    public static WordBank load(Context context) throws Exception {
        WordBank bank = new WordBank();
        try (InputStream input = context.getAssets().open("cet_words.json")) {
            bank.read(input);
        }
        bank.finish();
        if (bank.mixed.isEmpty()) {
            throw new IllegalStateException("word bank is empty");
        }
        return bank;
    }

    public static WordBank fallback() {
        WordBank bank = new WordBank();
        String[][] data = {
                {"apple", "苹果"}, {"forest", "森林"}, {"river", "河流"},
                {"star", "星星"}, {"flower", "花朵"}, {"cloud", "云朵"},
                {"brave", "勇敢的"}, {"friend", "朋友"}, {"dream", "梦想"},
                {"sunshine", "阳光"}, {"magic", "魔法"}, {"journey", "旅程"}
        };
        for (String[] row : data) {
            bank.cet4.add(new Word(row[0], "", "n. " + row[1], "n", "", "", LEVEL_CET4));
        }
        bank.finish();
        return bank;
    }

    private void read(InputStream input) throws Exception {
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line);
            }
        }

        JSONArray array = new JSONArray(builder.toString());
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) {
                continue;
            }
            String word = item.optString("w", "").trim();
            String meaning = item.optString("m", "").trim();
            if (word.isEmpty() || meaning.isEmpty()) {
                continue;
            }
            Word entry = new Word(
                    word,
                    item.optString("p", "").trim(),
                    meaning,
                    item.optString("pos", "").trim(),
                    item.optString("s", "").trim(),
                    item.optString("st", "").trim(),
                    item.optInt("l", LEVEL_CET4)
            );
            if (entry.level == LEVEL_CET6) {
                cet6.add(entry);
            } else {
                cet4.add(entry);
            }
        }
    }

    private void finish() {
        mixed.clear();
        mixed.addAll(cet4);
        mixed.addAll(cet6);
    }

    public List<Word> wordsFor(int level) {
        if (level == LEVEL_CET6) {
            return cet6.isEmpty() ? mixed : cet6;
        }
        if (level == LEVEL_MIXED) {
            return mixed;
        }
        return cet4.isEmpty() ? mixed : cet4;
    }

    public int size(int level) {
        if (level == LEVEL_CET6) {
            return cet6.size();
        }
        if (level == LEVEL_MIXED) {
            return mixed.size();
        }
        return cet4.size();
    }
}
