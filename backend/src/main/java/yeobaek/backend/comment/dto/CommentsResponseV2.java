package yeobaek.backend.comment.dto;

import java.util.List;

public record CommentsResponseV2(List<CommentResponseV2> comments) {

    public CommentsResponseV2 {
        comments = List.copyOf(comments);
    }
}
