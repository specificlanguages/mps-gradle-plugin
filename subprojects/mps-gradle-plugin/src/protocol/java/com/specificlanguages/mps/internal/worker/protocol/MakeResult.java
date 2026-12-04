package com.specificlanguages.mps.internal.worker.protocol;

import java.util.List;

/** The result of one module make, with the messages MPS reported. */
public record MakeResult(Outcome outcome, List<Message> messages) {
    public MakeResult {
        messages = List.copyOf(messages);
    }

    public enum Outcome {SUCCESS, FAILED, NOTHING_TO_GENERATE}

    public record Message(Kind kind, String text) {
        public enum Kind {ERROR, WARNING, INFO}
    }
}
