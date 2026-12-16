package com.example.wordgrove;

public class Word {
    public final String word;
    public final String phonetic;
    public final String meaning;
    public final String pos;
    public final String sentence;
    public final String sentenceTranslation;
    public final int level;

    public Word(String word, String phonetic, String meaning, String pos,
                String sentence, String sentenceTranslation, int level) {
        this.word = word;
        this.phonetic = phonetic;
        this.meaning = meaning;
        this.pos = pos;
        this.sentence = sentence;
        this.sentenceTranslation = sentenceTranslation;
        this.level = level;
    }
}
