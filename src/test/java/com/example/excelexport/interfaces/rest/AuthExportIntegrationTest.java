package com.example.excelexport.interfaces.rest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 鉴权 + 任务落库的端到端测试：H2（MySQL 模式）建表，真实走注册/登录/JWT/提交/查询/下载。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class AuthExportIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    public void registerLoginSubmitQueryDownloadOwnTaskOnly() throws Exception {
        String tokenA = registerAndGetToken("alice01", "password123");
        String tokenB = registerAndGetToken("bob02", "password456");

        // 未登录提交/查询 -> 401
        mockMvc.perform(post("/api/employees/exports")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/exports/whatever"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/exports/whatever/download"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/employees/exports/status-sheets")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/employees/exports/department-report")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());

        // A 提交导出（员工表为空，异步任务应成功写出只有表头的文件）
        MvcResult submit = mockMvc.perform(post("/api/employees/exports")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode submitJson = objectMapper.readTree(submit.getResponse().getContentAsString());
        String taskId = submitJson.get("taskId").asText();
        assertFalse(submitJson.has("filePath"), "响应不应包含服务器绝对路径");
        assertFalse(submitJson.has("errorMessage"), "响应不应包含原始错误信息");

        // 轮询到 SUCCESS
        JsonNode progress = null;
        for (int i = 0; i < 50; i++) {
            MvcResult result = mockMvc.perform(get("/api/exports/" + taskId)
                            .header("Authorization", "Bearer " + tokenA))
                    .andExpect(status().isOk())
                    .andReturn();
            progress = objectMapper.readTree(result.getResponse().getContentAsString());
            if ("SUCCESS".equals(progress.get("status").asText())
                    || "FAILED".equals(progress.get("status").asText())) {
                break;
            }
            Thread.sleep(200L);
        }
        assertEquals("SUCCESS", progress.get("status").asText());
        assertEquals(100, progress.get("progressPercent").asInt());
        assertTrue(progress.get("fileName").asText().endsWith(".xlsx"));

        // 本人可下载
        mockMvc.perform(get("/api/exports/" + taskId + "/download")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk());

        // 别人查询/下载统一 404
        mockMvc.perform(get("/api/exports/" + taskId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/exports/" + taskId + "/download")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());
    }

    @Test
    public void loginFailuresAndValidation() throws Exception {
        registerAndGetToken("carol03", "password789");

        // 重复注册 -> 409
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"carol03\",\"password\":\"password789\"}"))
                .andExpect(status().isConflict());

        // 密码错误 -> 401；用户不存在 -> 同样 401
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"carol03\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nobody99\",\"password\":\"password789\"}"))
                .andExpect(status().isUnauthorized());

        // 正确登录 -> 200 且带 token
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"carol03\",\"password\":\"password789\"}"))
                .andExpect(status().isOk())
                .andReturn();
        assertTrue(objectMapper.readTree(login.getResponse().getContentAsString())
                .get("token").asText().length() > 20);

        // 密码太短 -> 400
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"dave04\",\"password\":\"short\"}"))
                .andExpect(status().isBadRequest());

        // 伪造 token -> 401
        mockMvc.perform(get("/api/exports/whatever")
                        .header("Authorization", "Bearer not-a-real-token"))
                .andExpect(status().isUnauthorized());

        // 带坏 token 重新登录不应被挡住
        mockMvc.perform(post("/api/auth/login")
                        .header("Authorization", "Bearer not-a-real-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"carol03\",\"password\":\"password789\"}"))
                .andExpect(status().isOk());
    }

    private String registerAndGetToken(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }
}
