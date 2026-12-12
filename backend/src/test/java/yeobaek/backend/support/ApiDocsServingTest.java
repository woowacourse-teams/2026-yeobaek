package yeobaek.backend.support;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

class ApiDocsServingTest extends IntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("OpenAPI 스펙이 서빙된다")
    void serveOpenApiSpec() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$['paths']['/api/admin/books/{bookId}']['delete']").exists())
                .andExpect(jsonPath("$['paths']['/api/members/me']['delete']").exists())
                .andExpect(jsonPath("$['paths']['/api/members/me/blocks']['get']").exists())
                .andExpect(jsonPath("$['paths']['/api/members/me/blocks/{memberId}']['put']").exists())
                .andExpect(jsonPath("$['paths']['/api/members/me/blocks/{memberId}']['delete']").exists())
                .andExpect(jsonPath("$['paths']['/api/comments/{commentId}/reports']['post']").exists())
                .andExpect(jsonPath(
                        "$['paths']['/api/comments/{commentId}/reports']['post']['responses']['204']")
                        .exists())
                .andExpect(jsonPath(
                        "$['paths']['/api/comments/{commentId}/reports']['post']['parameters'][0]['name']")
                        .value("commentId"))
                .andExpect(jsonPath(
                        "$['paths']['/api/comments/{commentId}/reports']['post']['parameters'][0]['in']")
                        .value("path"))
                .andExpect(jsonPath(
                        "$['paths']['/api/comments/{commentId}/reports']['post']['parameters'][0]['required']")
                        .value(true))
                .andExpect(jsonPath(
                        "$['paths']['/api/comments/{commentId}/reports']['post']['requestBody']")
                        .doesNotExist())
                .andExpect(jsonPath(
                        "$['components']['schemas']['ClubMemberResponse']['properties']['blocked']['type']")
                        .value("boolean"))
                .andExpect(jsonPath(
                        "$['components']['schemas']['ClubBookResponse']['properties']['status']['enum']")
                        .value(containsInAnyOrder("ACTIVE", "DELETED")))
                .andExpect(jsonPath(
                        "$['components']['schemas']['AdminAuthorBookResponse']['properties']['status']['enum']")
                        .value(containsInAnyOrder("ACTIVE", "DELETED")));
    }

    @Test
    @DisplayName("OpenAPI에서 AI 답변 조회의 성공, 대기 만료, 오류 응답을 구분한다")
    void describeAiReplyResponses() throws Exception {
        String responses = "$['paths']['/api/clubs/{clubId}/comments/{questionCommentId}/ai-reply']['get']['responses']";

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(responses + "['200']['content']['application/json']['schema']['$ref']")
                        .value("#/components/schemas/CommentResponseV2"))
                .andExpect(jsonPath(responses + "['204']").exists())
                .andExpect(jsonPath(responses + "['204']['content']").doesNotExist())
                .andExpect(jsonPath(responses + "['400']['content']['application/json']['schema']['$ref']")
                        .value("#/components/schemas/ErrorResponse"));
    }

    @Test
    @DisplayName("/docs 진입 시 Swagger UI로 리다이렉트된다")
    void redirectDocsToSwaggerUi() throws Exception {
        mockMvc.perform(get("/docs"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/swagger-ui/index.html")));
    }

    @Test
    @DisplayName("VO 요청 필드는 OpenAPI에서도 기존 문자열 타입으로 노출한다")
    void requestSchemasRemainStrings() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.MemberCreateRequest.properties.nickname.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.MemberNicknameUpdateRequest.properties.nickname.type")
                        .value("string"))
                .andExpect(jsonPath("$.components.schemas.ClubCreateRequest.properties.name.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.ClubJoinRequest.properties.joinCode.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.CommentCreateRequest.properties.content.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.CommentUpdateRequest.properties.content.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.BookUploadRequest.properties.title.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.ChapterUploadRequest.properties.title.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.SentenceUploadRequest.properties.content.type").value("string"));
    }
}
