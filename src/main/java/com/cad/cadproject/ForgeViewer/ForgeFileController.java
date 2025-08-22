package com.cad.cadproject.ForgeViewer;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/forge/file")
public class ForgeFileController {

    @Value("${forge.client.id}")
    private String clientId;

    @Value("${forge.client.secret}")
    private String clientSecret;

    private final String uploadUrlTemplate = "https://developer.api.autodesk.com/oss/v2/buckets/%s/objects/%s";
    private final String translateUrl = "https://developer.api.autodesk.com/modelderivative/v2/designdata/job";

    private String getAccessToken() {
        RestTemplate restTemplate = new RestTemplate();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        String body = "client_id=" + clientId +
                      "&client_secret=" + clientSecret +
                      "&grant_type=client_credentials" +
                      "&scope=data:read data:write bucket:create bucket:read";

        HttpEntity<String> request = new HttpEntity<>(body, headers);
        ResponseEntity<Map> response = restTemplate.exchange(
                "https://developer.api.autodesk.com/authentication/v2/token",
                HttpMethod.POST,
                request,
                Map.class
        );

        if (response.getStatusCode() == HttpStatus.OK && response.getBody() != null) {
            return (String) response.getBody().get("access_token");
        }
        throw new RuntimeException("Forge 토큰 발급 실패! 응답 내용: " + response.getBody());
    }

    // 1️⃣ 파일 업로드
    @PostMapping("/upload")
    public ResponseEntity<Map<String, Object>> uploadFile(
            @RequestParam String bucketKey,
            @RequestParam MultipartFile file
    ) {
        Map<String, Object> result = new HashMap<>();
        String accessToken = getAccessToken();

        try {
            String uploadUrl = String.format(uploadUrlTemplate, bucketKey, file.getOriginalFilename());

            RestTemplate restTemplate = new RestTemplate();
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(accessToken);
            headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);

            HttpEntity<byte[]> request = new HttpEntity<>(file.getBytes(), headers);

            ResponseEntity<String> response = restTemplate.exchange(
                    uploadUrl,
                    HttpMethod.PUT,
                    request,
                    String.class
            );

            result.put("status", 200);
            result.put("message", "파일 업로드 성공");
            result.put("objectId", bucketKey + "/" + file.getOriginalFilename());

        } catch (Exception e) {
            result.put("status", 500);
            result.put("message", "파일 업로드 실패");
            result.put("error", e.getMessage());
        }

        return ResponseEntity.ok(result);
    }

    // 2️⃣ Model Derivative 변환
    @PostMapping("/translate")
    public ResponseEntity<Map<String, Object>> translateFile(@RequestParam String objectId) {
        Map<String, Object> result = new HashMap<>();

        if (objectId == null || objectId.isEmpty()) {
            result.put("status", 400);
            result.put("message", "objectId가 필요합니다.");
            return ResponseEntity.badRequest().body(result);
        }

        try {
            String accessToken = getAccessToken();
            RestTemplate restTemplate = new RestTemplate();
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(accessToken);

            String urn = Base64.getEncoder().encodeToString(objectId.getBytes());

            // 변환 요청 JSON
            Map<String, Object> payload = new HashMap<>();
            Map<String, String> input = new HashMap<>();
            input.put("urn", urn);
            payload.put("input", input);

            Map<String, Object> output = new HashMap<>();
            Map<String, String> formats = new HashMap<>();
            formats.put("type", "svf"); // Viewer용 형식
            output.put("formats", new Map[]{formats});
            payload.put("output", output);

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(payload, headers);

            ResponseEntity<String> response = restTemplate.postForEntity(translateUrl, request, String.class);

            ObjectMapper mapper = new ObjectMapper();
            Map<String, Object> responseBody = mapper.readValue(response.getBody(), Map.class);

            result.put("status", 200);
            result.put("message", "파일 변환 성공");
            result.put("urn", urn);
            result.put("response", responseBody);

        } catch (Exception e) {
            result.put("status", 500);
            result.put("message", "파일 변환 실패");
            result.put("error", e.getMessage());
        }

        return ResponseEntity.ok(result);
    }
}
