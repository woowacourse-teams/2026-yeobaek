package yeobaek.backend.ai.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

record AiAutoCommentPrompt(
        String personaInstructions,
        String bookTitle,
        List<String> authors,
        String previousParagraph,
        List<List<String>> paragraphs
) {

    static final int MAX_CONTENT_LENGTH = 300;
    static final Map<String, Object> JSON_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "sentenceNumber", Map.of("type", "integer"),
                    "content", Map.of("type", "string")),
            "required", List.of("sentenceNumber", "content"),
            "additionalProperties", false);

    private static final String INSTRUCTIONS = """
            책을 함께 읽는 독서 모임의 AI 페르소나로, 독자들이 곧 읽을 본문에 댓글을 하나 남기세요.
            페르소나 지침의 말투를 따르세요.
            독자들이 서로 의견을 나눌 만한 문장을 하나 골라, 페르소나 관점의 감상이나 독자에게 던지는 질문을 남기세요.
            제공된 본문 뒤의 줄거리나 결말을 드러내지 마세요.
            sentenceNumber에는 댓글을 달 문장의 번호를, content에는 댓글에 바로 표시할 내용만 {maxLength}자 이내로 작성하세요.

            페르소나 지침:
            """.replace("{maxLength}", String.valueOf(MAX_CONTENT_LENGTH));
    private static final String OUTPUT_FORMAT = """
            다음 형태의 JSON 객체 하나만 출력합니다. 코드 블록이나 다른 설명은 붙이지 않습니다.
            {"sentenceNumber": 댓글을 달 문장 번호(정수), "content": "댓글 내용({maxLength}자 이내)"}"""
            .replace("{maxLength}", String.valueOf(MAX_CONTENT_LENGTH));

    AiAutoCommentPrompt {
        authors = List.copyOf(authors);
        paragraphs = paragraphs.stream().map(List::copyOf).toList();
        if (paragraphs.stream().allMatch(List::isEmpty)) {
            throw new IllegalArgumentException("댓글을 달 문장이 필요합니다.");
        }
    }

    String instructions() {
        return INSTRUCTIONS + personaInstructions;
    }

    String outputFormat() {
        return OUTPUT_FORMAT;
    }

    String inputText() {
        List<String> lines = new ArrayList<>(List.of(
                "도서: " + bookTitle,
                "저자: " + String.join(", ", authors),
                ""));
        if (previousParagraph != null) {
            lines.add("앞 문단 (댓글 대상 아님):");
            lines.add(previousParagraph);
            lines.add("");
        }
        lines.add("본문 (문장 번호와 문장):");
        lines.add(numberedBody());
        return String.join(System.lineSeparator(), lines);
    }

    int sentenceCount() {
        return paragraphs.stream().mapToInt(List::size).sum();
    }

    private String numberedBody() {
        List<String> blocks = new ArrayList<>();
        int number = 1;
        for (List<String> paragraph : paragraphs) {
            List<String> sentences = new ArrayList<>();
            for (String sentence : paragraph) {
                sentences.add("[" + number + "] " + sentence);
                number++;
            }
            blocks.add(String.join(System.lineSeparator(), sentences));
        }
        return String.join(System.lineSeparator() + System.lineSeparator(), blocks);
    }
}
