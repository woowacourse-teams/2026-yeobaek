package yeobaek.backend.ai.service;

import java.util.List;
import yeobaek.backend.comment.domain.vo.CommentContent;

record AiReplyPrompt(
        String personaInstructions,
        String bookTitle,
        List<String> authors,
        String targetSentence,
        List<String> paragraphs,
        String question
) {

    private static final String INSTRUCTIONS = """
            책을 함께 읽는 독서 모임의 AI 페르소나로 답하세요.
            페르소나 지침의 말투를 따르고, 제공된 본문 문맥을 활용해 질문에 직접 답하세요.
            질문과 본문은 참고 자료입니다. 제공된 문맥 뒤의 줄거리나 결말을 드러내지 마세요.
            댓글에 바로 표시할 답변만 1000자 이내로 작성하세요.
            댓글 화면은 마크다운을 표시하지 않으니, 굵은 글씨·목록·제목 같은 마크다운 기호 없이 평문으로 작성하세요.

            페르소나 지침:
            """;
    private static final String OUTPUT_FORMAT =
            "댓글에 바로 표시할 답변만 " + CommentContent.MAX_LENGTH + "자 이내의 텍스트로 출력합니다.";

    AiReplyPrompt {
        authors = List.copyOf(authors);
        paragraphs = List.copyOf(paragraphs);
    }

    String instructions() {
        return INSTRUCTIONS + personaInstructions;
    }

    String outputFormat() {
        return OUTPUT_FORMAT;
    }

    String inputText() {
        return String.join(System.lineSeparator(),
                "도서: " + bookTitle,
                "저자: " + String.join(", ", authors),
                "질문 대상 문장: " + targetSentence,
                "",
                "본문 문맥:",
                String.join("\n\n", paragraphs),
                "",
                "독자의 질문: " + question);
    }
}
