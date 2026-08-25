# RikkeiPay Assistant - Bài 4: Quản Lý Prompt Tập Trung với Langfuse Prompt Registry Kèm Caching & Fallback

Dự án mẫu triển khai kiến trúc **Quản lý System Prompt tập trung từ Langfuse Prompt Registry** kết hợp **In-Memory Cache (TTL 60s)** và **Defensive Fallback Prompt** nhằm tối ưu độ trễ xử lý AI xuống ~0ms và bảo đảm tính sẵn sàng 100% khi máy chủ Langfuse ngoại tuyến (offline).

---

## 📁 Cấu Trúc Dự Án Độc Lập

```
Bai04/
├── build.gradle                          # Cấu hình Gradle & Langfuse Java SDK, Jackson
├── THUYET_MINH_KIEN_TRUC.md             # Thuyết minh chi tiết kiến trúc 4 tầng Caching & Fallback
├── README.md                             # Hướng dẫn chạy và tài liệu kiểm thử
└── src/
    ├── main/
    │   ├── java/com/bai04/
    │   │   ├── Bai04Application.java    # Spring Boot Main Application
    │   │   ├── config/
    │   │   │   └── LangfuseConfig.java   # Cấu hình Bean LangfuseClient từ application.yml
    │   │   ├── controller/
    │   │   │   └── PromptController.java # REST Controller render prompt & kiểm tra cache
    │   │   ├── dto/
    │   │   │   ├── PromptRenderRequest.java
    │   │   │   └── PromptRenderResponse.java
    │   │   └── service/
    │   │       └── PromptRegistryService.java # Dịch vụ 4 tầng: Cache TTL -> Remote Fetch -> Fallback -> Compile
    │   └── resources/
    │       └── application.yml           # Cấu hình Host, Keys, Cache TTL (60s), Timeout (3s)
    └── test/
        └── java/com/bai04/
            ├── Bai04ApplicationTests.java
            └── service/
                └── PromptRegistryServiceTest.java # Unit & Integration Test kiểm chứng Caching & Fallback
```

---

## 🚀 Hướng Dẫn Khởi Chạy & Kiểm Thử

### 1. Chạy Unit Tests
```bash
./gradlew test --info
```

### 2. Khởi chạy Ứng Dụng Spring Boot
```bash
./gradlew bootRun
```

### 3. Kiểm thử REST Endpoints
* **Render Prompt kèm biến động:**
```bash
curl -X POST http://localhost:8080/api/v1/prompts/render \
  -H "Content-Type: application/json" \
  -d '{"promptName":"banking_transfer_prompt","variables":{"user_name":"Nguyen Van A","current_balance":"50,000,000 VND"}}'
```

* **Xóa Cache kiểm tra Cache Miss:**
```bash
curl -X POST http://localhost:8080/api/v1/prompts/clear-cache
```
