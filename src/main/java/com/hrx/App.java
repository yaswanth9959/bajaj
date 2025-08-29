package com.hrx;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.http.*;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

import java.io.File;
import java.io.FileWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

@SpringBootApplication
public class App {

    public static void main(String[] args) {
        SpringApplication.run(App.class, args);
    }

    @Value("${app.name}")      private String applicantName;
    @Value("${app.regNo}")     private String regNo;
    @Value("${app.email}")     private String email;
    @Value("${app.finalSqlPath}") private String finalSqlPath;
    @Value("${app.baseUrl}")   private String baseUrl;
    @Value("${app.bearerAuth:true}") private boolean bearerAuth;

    @Bean
    RestTemplate restTemplate() { return new RestTemplate(); }

    @Bean
    CommandLineRunner run(RestTemplate rt) {
        return args -> {
            System.out.println("=== HRX SQL Submitter starting ===");
            System.out.println("Applicant: " + applicantName + " | RegNo: " + regNo + " | Email: " + email);

            // 1) Generate webhook
            String generateUrl = baseUrl + "/generateWebhook/JAVA";
            GenerateWebhookRequest payloadReq = new GenerateWebhookRequest(applicantName, regNo, email);

            HttpHeaders genHeaders = new HttpHeaders();
            genHeaders.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<GenerateWebhookRequest> genReq = new HttpEntity<>(payloadReq, genHeaders);

            ResponseEntity<GenerateWebhookResponse> genResp;
            try {
                genResp = rt.exchange(generateUrl, HttpMethod.POST, genReq, GenerateWebhookResponse.class);
            } catch (Exception ex) {
                throw new IllegalStateException("Failed to call generateWebhook: " + ex.getMessage(), ex);
            }

            if (!genResp.getStatusCode().is2xxSuccessful() || genResp.getBody() == null) {
                throw new IllegalStateException("generateWebhook returned non-2xx: " + genResp.getStatusCode());
            }

            GenerateWebhookResponse gw = genResp.getBody();
            String webhookUrl = gw.getWebhook();
            String accessToken = gw.getAccessToken();

            System.out.println("Received webhook: " + webhookUrl);
            System.out.println("Received accessToken: " + (StringUtils.hasText(accessToken) ? "[REDACTED]" : "(none)"));

            // 2) Determine question by last two digits of regNo
            boolean odd = isOddByLastTwoDigits(regNo);
            int question = odd ? 1 : 2;
            System.out.println("Assigned question: " + question);

            // 3) Provide final SQL for chosen question (replace if you want)
            String finalSql = finalSqlForQuestion(question);

            // store SQL to file
            File out = new File(finalSqlPath);
            try (FileWriter fw = new FileWriter(out, StandardCharsets.UTF_8)) {
                fw.write(finalSql);
            }
            System.out.println("Final SQL written to: " + out.getAbsolutePath());

            // 4) Post finalQuery to testWebhook endpoint with Authorization header (JWT)
            String postUrl = baseUrl + "/testWebhook/JAVA";
            HttpHeaders postHeaders = new HttpHeaders();
            postHeaders.setContentType(MediaType.APPLICATION_JSON);
            if (StringUtils.hasText(accessToken)) {
                postHeaders.set("Authorization", bearerAuth ? "Bearer " + accessToken : accessToken);
            }

            Map<String,String> body = new HashMap<>();
            body.put("finalQuery", finalSql);
            HttpEntity<Map<String,String>> postReq = new HttpEntity<>(body, postHeaders);

            ResponseEntity<String> postResp;
            try {
                postResp = rt.exchange(postUrl, HttpMethod.POST, postReq, String.class);
            } catch (Exception ex) {
                throw new IllegalStateException("Failed to call testWebhook: " + ex.getMessage(), ex);
            }

            System.out.println("Submission HTTP status: " + postResp.getStatusCode());
            System.out.println("Submission response body: " + postResp.getBody());
            System.out.println("=== Done ===");
            // exit app
            System.exit(0);
        };
    }

    private static boolean isOddByLastTwoDigits(String regNo) {
        if (regNo == null) throw new IllegalArgumentException("regNo null");
        String digits = regNo.replaceAll("\\D+", "");
        if (digits.length() == 0) throw new IllegalArgumentException("regNo has no digits");
        String lastTwo = digits.length() >= 2 ? digits.substring(digits.length() - 2) : digits;
        int n = Integer.parseInt(lastTwo);
        return (n % 2) == 1;
    }

    /**
     * Put the final SQL here. For the problem you provided earlier,
     * the SQL that finds the highest salary not on day 1 plus name, age and department:
     */
    private static String finalSqlForQuestion(int q) {
        // This is the final SQL query to submit (single-line string).
        // Question mapping: we assume your regNo ends odd -> Q1; even -> Q2.
        // Replace/modify this string if you need the other question.
        return "SELECT p.AMOUNT AS SALARY, CONCAT(e.FIRST_NAME, ' ', e.LAST_NAME) AS NAME, " +
               "TIMESTAMPDIFF(YEAR, e.DOB, CURDATE()) AS AGE, d.DEPARTMENT_NAME " +
               "FROM PAYMENTS p " +
               "JOIN EMPLOYEE e ON p.EMP_ID = e.EMP_ID " +
               "JOIN DEPARTMENT d ON e.DEPARTMENT = d.DEPARTMENT_ID " +
               "WHERE DAY(p.PAYMENT_TIME) <> 1 " +
               "ORDER BY p.AMOUNT DESC LIMIT 1;";
    }

    // DTOs

    public static class GenerateWebhookRequest {
        private String name;
        private String regNo;
        private String email;
        public GenerateWebhookRequest() {}
        public GenerateWebhookRequest(String name, String regNo, String email) {
            this.name = name; this.regNo = regNo; this.email = email;
        }
        public String getName() { return name; }
        public String getRegNo() { return regNo; }
        public String getEmail() { return email; }
        public void setName(String name) { this.name = name; }
        public void setRegNo(String regNo) { this.regNo = regNo; }
        public void setEmail(String email) { this.email = email; }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class GenerateWebhookResponse {
        private String webhook;
        @JsonProperty("accessToken")
        private String accessToken;
        public String getWebhook() { return webhook; }
        public void setWebhook(String webhook) { this.webhook = webhook; }
        public String getAccessToken() { return accessToken; }
        public void setAccessToken(String accessToken) { this.accessToken = accessToken; }
    }
}
