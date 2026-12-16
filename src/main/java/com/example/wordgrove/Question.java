package com.example.wordgrove;

import java.util.List;

public class Question {
    public enum Type {
        EN_TO_CN,
        CN_TO_EN,
        CLOZE,
        SPELL,
        LISTEN
    }

    public final Type type;
    public final Word word;
    public final String instruction;
    public final String prompt;
    public final List<String> options;
    public final int answerIndex;
    public final String correctAnswer;
    public final String masked;

    public Question(Type type, Word word, String instruction, String prompt,
                    List<String> options, int answerIndex, String correctAnswer, String masked) {
        this.type = type;
        this.word = word;
        this.instruction = instruction;
        this.prompt = prompt;
        this.options = options;
        this.answerIndex = answerIndex;
        this.correctAnswer = correctAnswer;
        this.masked = masked;
    }
}
