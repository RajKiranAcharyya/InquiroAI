package com.inquiroai.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.inquiroai.service.LlmClient;
import java.io.ByteArrayOutputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
class QaControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private LlmClient llmClient;

    @Test
    void servesHtmlCssJsFrontendAndHealthEndpoint() throws Exception {
        when(llmClient.getModelId()).thenReturn("openai/gpt-oss-120b");
        when(llmClient.isConfigured()).thenReturn(true);

        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("index.html"));

        mockMvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("InquiroAI")))
                .andExpect(content().string(containsString("PDF")))
                .andExpect(content().string(containsString("DOCX")))
                .andExpect(content().string(not(containsString("PPTX"))))
                .andExpect(content().string(containsString("/js/app.js")));

        mockMvc.perform(get("/css/styles.css"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(".app-shell")));

        mockMvc.perform(get("/js/app.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("uploadDocuments")));

        mockMvc.perform(get("/js/api.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/api/upload")));

        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ok"))
                .andExpect(jsonPath("$.model").value("openai/gpt-oss-120b"))
                .andExpect(jsonPath("$.api_key_configured").value(true));
    }

    @Test
    void endToEndUploadAskAndClearSessionWorkflow() throws Exception {
        when(llmClient.generate(anyString())).thenReturn(
                "The framework includes Govern, Identify, Protect, Detect, Respond, and Recover. (nist.pdf, page 1)"
        );

        byte[] pdfBytes = createPdf("The NIST CSF 2.0 core functions are Govern, Identify, Protect, Detect, Respond, and Recover.");
        MockMultipartFile pdfFile = new MockMultipartFile(
                "files",
                "nist.pdf",
                MediaType.APPLICATION_PDF_VALUE,
                pdfBytes
        );

        MvcResult uploadResult = mockMvc.perform(multipart("/api/upload").file(pdfFile))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.file_count").value(1))
                .andExpect(jsonPath("$.unit_count").value(1))
                .andExpect(jsonPath("$.chunk_count").value(1))
                .andExpect(jsonPath("$.session_id").isNotEmpty())
                .andReturn();

        JsonNode uploadJson = objectMapper.readTree(uploadResult.getResponse().getContentAsString());
        String sessionId = uploadJson.get("session_id").asText();

        String askPayload = objectMapper.writeValueAsString(
                java.util.Map.of("session_id", sessionId, "question", "What are the NIST CSF 2.0 functions?")
        );

        mockMvc.perform(post("/api/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(askPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value(containsString("Govern")))
                .andExpect(jsonPath("$.sources[0].file").value("nist.pdf"))
                .andExpect(jsonPath("$.sources[0].source").value("page 1"))
                .andExpect(jsonPath("$.chunks[0].file").value("nist.pdf"));

        // Blank question validation
        String emptyAskPayload = objectMapper.writeValueAsString(
                java.util.Map.of("session_id", sessionId, "question", "   ")
        );
        mockMvc.perform(post("/api/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(emptyAskPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Enter a question before asking."));

        // Clear session then verify 404
        mockMvc.perform(delete("/api/session/{sessionId}", sessionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("cleared"));

        mockMvc.perform(post("/api/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(askPayload))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsUnsupportedUploadTypeCleanly() throws Exception {
        MockMultipartFile txtFile = new MockMultipartFile(
                "files",
                "readme.txt",
                MediaType.TEXT_PLAIN_VALUE,
                "hello".getBytes()
        );

        mockMvc.perform(multipart("/api/upload").file(txtFile))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("Upload PDF or DOCX files.")));

        MockMultipartFile pptxFile = new MockMultipartFile(
                "files",
                "slides.pptx",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                new byte[]{1, 2, 3}
        );

        mockMvc.perform(multipart("/api/upload").file(pptxFile))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("Upload PDF or DOCX files.")));

        mockMvc.perform(multipart("/api/upload"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Select at least one document to upload."));
    }

    private static byte[] createPdf(String text) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(doc, page)) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                stream.newLineAtOffset(50, 700);
                stream.showText(text);
                stream.endText();
            }
            doc.save(out);
            return out.toByteArray();
        }
    }
}
