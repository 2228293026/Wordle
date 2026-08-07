package com.example.wordle;

public class Tile {
    public char letter;
    public State state; // EMPTY, FILLED, REVEALED
    public Feedback feedback; // ABSENT, PRESENT, CORRECT

    public enum State { EMPTY, FILLED, REVEALED }
    public enum Feedback { ABSENT, PRESENT, CORRECT }

    public Tile() {
        this.letter = '\0';
        this.state = State.EMPTY;
        this.feedback = Feedback.ABSENT;
    }

    public Tile(char letter) {
        this.letter = letter;
        this.state = State.FILLED;
        this.feedback = Feedback.ABSENT;
    }

    public void reset() {
        this.letter = '\0';
        this.state = State.EMPTY;
        this.feedback = Feedback.ABSENT;
    }

    public boolean isEmpty() { return state == State.EMPTY; }
    public boolean isFilled() { return state == State.FILLED; }
    public boolean isRevealed() { return state == State.REVEALED; }
}
