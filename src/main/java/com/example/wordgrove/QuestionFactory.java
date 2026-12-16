package com.example.wordgrove;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.regex.Pattern;

public class QuestionFactory {
    private final WordBank bank;
    private final Random random = new Random();
    private final List<String> recent = new ArrayList<>();

    public QuestionFactory(WordBank bank) {
        this.bank = bank;
    }

    public Question next(int level, boolean allowListening) {
        List<Word> pool = bank.wordsFor(level);
        if (pool == null || pool.isEmpty()) {
            return null;
        }

        Word word = pickWord(pool);
        List<Question.Type> types = new ArrayList<>();
        types.add(Question.Type.EN_TO_CN);
        types.add(Question.Type.EN_TO_CN);
        types.add(Question.Type.CN_TO_EN);
        types.add(Question.Type.CN_TO_EN);
        if (hasCloze(word)) {
            types.add(Question.Type.CLOZE);
            types.add(Question.Type.CLOZE);
        }
        if (word.word.length() <= 12) {
            types.add(Question.Type.SPELL);
        }
        if (allowListening) {
            types.add(Question.Type.LISTEN);
        }

        Question.Type type = types.get(random.nextInt(types.size()));
        if (type == Question.Type.CLOZE) {
            Question cloze = clozeQuestion(word, pool);
            if (cloze != null) {
                return cloze;
            }
            type = Question.Type.EN_TO_CN;
        }
        if (type == Question.Type.CN_TO_EN) {
            return multipleChoice(Question.Type.CN_TO_EN, word, pool, false,
                    word.meaning, "请选择对应的英文单词");
        }
        if (type == Question.Type.SPELL) {
            return new Question(Question.Type.SPELL, word,
                    "根据中文和提示拼写单词", word.meaning,
                    new ArrayList<String>(), -1, word.word, mask(word.word));
        }
        if (type == Question.Type.LISTEN) {
            return multipleChoice(Question.Type.LISTEN, word, pool, false,
                    "听发音，选择正确的单词", "点击“再听一遍”播放发音");
        }
        return multipleChoice(Question.Type.EN_TO_CN, word, pool, true,
                word.word, "请选择这个单词的中文意思");
    }

    private Word pickWord(List<Word> pool) {
        Word chosen = null;
        for (int attempt = 0; attempt < 30; attempt++) {
            Word candidate = pool.get(random.nextInt(pool.size()));
            if (!recent.contains(candidate.word.toLowerCase(Locale.US))) {
                chosen = candidate;
                break;
            }
        }
        if (chosen == null) {
            chosen = pool.get(random.nextInt(pool.size()));
        }
        recent.add(chosen.word.toLowerCase(Locale.US));
        if (recent.size() > 40) {
            recent.remove(0);
        }
        return chosen;
    }

    private Question multipleChoice(Question.Type type, Word word, List<Word> pool,
                                    boolean byMeaning, String prompt, String instruction) {
        List<Word> distractors = pickDistractors(pool, word, 3, true, byMeaning);
        List<String> options = new ArrayList<>();
        String correct = byMeaning ? word.meaning : word.word;
        options.add(correct);
        for (Word distractor : distractors) {
            options.add(byMeaning ? distractor.meaning : distractor.word);
        }
        Collections.shuffle(options, random);
        return new Question(type, word, instruction, prompt, options,
                options.indexOf(correct), correct, "");
    }

    private Question clozeQuestion(Word word, List<Word> pool) {
        if (!hasCloze(word)) {
            return null;
        }
        String blanked = Pattern.compile(
                        "(?i)(?<![A-Za-z])" + Pattern.quote(word.word) + "(?![A-Za-z])")
                .matcher(word.sentence)
                .replaceAll("____");
        if (blanked.equals(word.sentence)) {
            return null;
        }
        return multipleChoice(Question.Type.CLOZE, word, pool, false,
                blanked, "选择最合适的单词填入空白处");
    }

    private boolean hasCloze(Word word) {
        if (word.sentence == null || word.sentence.isEmpty()) {
            return false;
        }
        if (!containsWord(word.sentence, word.word)) {
            return false;
        }
        return word.sentence.trim().split("\\s+").length >= 4;
    }

    private boolean containsWord(String text, String word) {
        return Pattern.compile(
                        "(?i)(?<![A-Za-z])" + Pattern.quote(word) + "(?![A-Za-z])")
                .matcher(text)
                .find();
    }

    private List<Word> pickDistractors(List<Word> pool, Word correct, int count,
                                       boolean samePos, boolean byMeaning) {
        List<Word> result = new ArrayList<>();
        Set<String> used = new HashSet<>();
        used.add(key(correct, byMeaning));
        collectDistractors(pool, correct, result, used, count, samePos, byMeaning);
        if (result.size() < count) {
            collectDistractors(pool, correct, result, used, count, false, byMeaning);
        }
        return result;
    }

    private void collectDistractors(List<Word> pool, Word correct, List<Word> result,
                                    Set<String> used, int count, boolean samePos,
                                    boolean byMeaning) {
        List<Word> candidates = new ArrayList<>();
        for (Word candidate : pool) {
            if (candidate == correct) {
                continue;
            }
            if (samePos && !correct.pos.isEmpty() && !candidate.pos.equals(correct.pos)) {
                continue;
            }
            if (used.contains(key(candidate, byMeaning))) {
                continue;
            }
            candidates.add(candidate);
        }
        Collections.shuffle(candidates, random);
        for (Word candidate : candidates) {
            if (result.size() >= count) {
                break;
            }
            String candidateKey = key(candidate, byMeaning);
            if (used.add(candidateKey)) {
                result.add(candidate);
            }
        }
    }

    private String key(Word word, boolean byMeaning) {
        return byMeaning ? word.meaning : word.word.toLowerCase(Locale.US);
    }

    private String mask(String word) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < word.length(); i++) {
            char c = word.charAt(i);
            if (i == 0 || !Character.isLetter(c)) {
                out.append(c);
            } else {
                out.append('_');
            }
            if (i < word.length() - 1) {
                out.append(' ');
            }
        }
        return out.toString();
    }
}
