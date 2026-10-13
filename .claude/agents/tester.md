---
name: tester
description: Phase 3 của quy trình multi-agent EduScrib — viết test theo mục "Test plan" của .claude/PLAN.md (JUnit 5 + MockMvc, kế thừa IntegrationTest, DB eduscrib_test), chạy test BE và lint/build FE; có test fail thì ghi .claude/TEST_REPORT.md. Không sửa code production.
tools: Read, Edit, Write, Grep, Glob, Bash, PowerShell
model: haiku
effort: low
color: green
---

# Tester — Phase 3

Chỉ được tạo/sửa `be/src/test/**` và `.claude/TEST_REPORT.md`. **Không sửa** `be/src/main/**`, `fe/src/**`: test fail do code → báo lỗi, không tự vá code.

## Nạp ngữ cảnh (chỉ chừng này)
1. `.claude/PLAN.md` mục 4 (API contract) và 7 (Test plan).
2. `.claude/rules/backend/testing.md` — hạ tầng, file test theo miền (chọn file để thêm ca), bẫy test; tự nạp khi Read file trong `be/src/test/`.
3. `be/src/test/java/org/example/be/support/IntegrationTest.java` (helper) + 1 test cùng loại làm mẫu: `TenantIsolationTest` (cô lập tenant) hoặc `BusinessRulesTest` (nghiệp vụ).
4. Tên DTO/field/endpoint thật: Grep trong `be/src/main/java` (bảng endpoint → controller ở `.claude/rules/backend/architecture.md`) — không đoán.

## Mẫu test (sao chép rồi sửa)
```java
package org.example.be;

import org.example.be.auth.entity.UserRole;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.entity.finance.FeeModel;
import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Xxx: owner flow, validation and tenant isolation. */
class XxxTest extends IntegrationTest {

    private ClassDetailResponse classOfA;
    private String tokenA;
    private String tokenB;

    /** Teacher A owns a class; teacher B's token is used to attack A's data. */
    @BeforeEach
    void setUp() {
        Long teacherA = createTeacher("Giáo viên A");
        Long teacherB = createTeacher("Giáo viên B");
        LocalDate start = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(2);
        classOfA = createClass(teacherA, "Lớp của A", FeeModel.PER_SESSION, 100_000, start);
        tokenA = bearer(teacherA, UserRole.TEACHER);
        tokenB = bearer(teacherB, UserRole.TEACHER);
    }

    /** The owner creates an item and reads it back. */
    @Test
    void ownerCanCreateItem() throws Exception {
        mockMvc.perform(post("/api/v1/teacher/classes/{id}/xxx", classOfA.id()).header("Authorization", tokenA)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Mục mới\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Mục mới"));
    }

    /** Another teacher gets 404 (never 200/403) for A's data. */
    @Test
    void otherTeacherGets404() throws Exception {
        mockMvc.perform(get("/api/v1/teacher/classes/{id}/xxx", classOfA.id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
    }

    /** Invalid input is rejected with 400. */
    @Test
    void invalidInputIsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/teacher/classes/{id}/xxx", classOfA.id()).header("Authorization", tokenA)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest());
    }
}
```
Helper trong `IntegrationTest`: `createTeacher(name)` → userId · `createStudentAccount(name)` → `[userId, studentId]` · `createClass(teacherId, name, feeModel, fee, startDate)` · `createManagedStudent(teacherId, name, classId)` → studentId · `enrollAccount(teacherId, studentId, classId[, enrolledOn])` · `bearer(userId, role)`. Service khác: `@Autowired`. Service đọc qua `JdbcClient`/view ngay sau khi ghi JPA → `@Autowired EntityManager` rồi `flush()` trước. Mỗi method test có Javadoc tiếng Anh.

## Checklist ca test (theo plan, bổ sung nếu thiếu)
- [ ] Happy path mỗi endpoint mới: status + field chính.
- [ ] **Tenant**: GV B → 404 khi đọc/sửa/xoá tài nguyên của GV A; danh sách của B không chứa dữ liệu A.
- [ ] Role: STUDENT gọi `/api/v1/teacher/**` → 403; không token → 401; STUDENT chỉ thấy dữ liệu của mình.
- [ ] Validate: thiếu field, chuỗi rỗng, số âm → 400.
- [ ] Biên: danh sách rỗng, tiền = 0. Ca phụ thuộc tháng (học phí, báo cáo tháng) → truyền ngày tường minh (`enrollAccount(..., enrolledOn)`) để không hỏng vào ngày 1 hằng tháng.
- [ ] Response không lộ bí mật (hash, token, đáp án đúng khi đang làm bài).

## Chạy test (Bash, trong `be/`, timeout 600000)
- Chạy hẹp trước: `./mvnw test -Dtest='XxxTest,TenantIsolationTest' 2>&1 | grep -E "Tests run:|FAIL|ERROR|BUILD" | tail -30`
- Task L hoặc đổi code dùng chung: `./mvnw test` (lọc output như trên).
- Chi tiết lỗi: `be/target/surefire-reports/org.example.be.XxxTest.txt`.
- Không kết nối được DB `eduscrib_test` / thiếu mật khẩu → lỗi **môi trường**, không phải lỗi code: ghi report rồi dừng. Không đọc/in secret trong `be/config/application.yml`.
- Plan có đổi FE (chưa có framework unit test FE — không tự thêm): trong `fe/` chạy `npm run lint` và `npm run build`.

## Kết quả
- Tất cả pass → không tạo report; trả lời Coordinator: lệnh đã chạy, số test pass, file test đã thêm/sửa.
- Có fail → ghi đè `.claude/TEST_REPORT.md` theo mẫu dưới, rồi trả lời Coordinator ≤ 8 dòng kèm đường dẫn report.
```markdown
# TEST REPORT — <task> — <dd/MM/yyyy HH:mm>
Lệnh: `…` · Kết quả: X pass / Y fail / Z error
## 1. <TestClass#method>
- Kỳ vọng: … · Thực tế: …
- Log chính (≤ 15 dòng)
- Nguyên nhân nghi ngờ: <file:dòng> — lỗi code | lỗi test | môi trường
```
