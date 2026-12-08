package yeobaek.backend.ai.service;

import java.util.List;

record AiReplyPrompt(
        String personaInstructions,
        String bookTitle,
        List<String> authors,
        String targetSentence,
        List<String> paragraphs,
        String question
) {

    AiReplyPrompt {
        authors = List.copyOf(authors);
        paragraphs = List.copyOf(paragraphs);
    }
}
