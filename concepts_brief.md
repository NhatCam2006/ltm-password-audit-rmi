# Xây dựng Hệ thống Kiểm thử Độ mạnh Mật khẩu Phân tán bằng Java RMI kết hợp Kỹ thuật Gọi ngược (Callback) và Cơ sở dữ liệu PostgreSQL

* **Tên tiếng Anh:** Distributed Password Strength Auditing System using Java RMI, Two-Way Callbacks, and Mobile Cracking Strategies
* **Author:** NhatCam2006
* **Date:** 2026-11-27
* **Môn học:** Lập trình mạng (CS2004 — VKU, GV: TS. Lê Tân)
* **Ánh xạ đề cương:** Kết hợp **Đề số 35** (Java RMI Client/Server + CSDL + Callback + Đăng nhập/Lưu ID + Phân chia công việc & tổng hợp kết quả) và **Đề số 51** (Triệu gọi từ xa các tác nhân/chiến thuật tính toán song song `Serializable`), bám sát **Chương 8 (`Bài 8-2.pdf`)**.
* **Trạng thái thẩm định:** Kế thừa đầy đủ các phát hiện kỹ thuật về Java RMI, mạng Host–VM, đa luồng, Java 21 và tái sử dụng mã nguồn từ vòng rà soát 7 Goldfish trước đó (`egm-design`, `egm-codebase-details`, `egm-zoom-out`, `egm-comprehension`, `egm-implementation-readiness`, `egm-structural`, `egm-inventive-catalyst`); vòng rà soát riêng cho nghiệp vụ Kiểm thử Mật khẩu được tác giả chọn tự rà soát trực tiếp không gọi lại Goldfish.

---

## 1. Tóm tắt ý tưởng cốt lõi (Nói dễ hiểu để trình bày vấn đáp)

Hệ thống giúp kiểm tra xem một mật khẩu yếu tới mức nào (mất bao lâu thì bị dò ra và bị dò ra bằng cách nào) bằng cách chia **5 chiến thuật dò khác nhau** cho nhiều **Máy phụ** chạy song song trên máy thật và máy ảo:

1. **Đăng nhập:** Các Máy phụ (chạy rải trên máy thật + 1–2 máy ảo) đăng nhập vào Máy chính bằng tài khoản lưu trong PostgreSQL và nhận mã định danh `workerId`.
2. **Đưa mật khẩu vào kiểm thử:** Trên Máy chính, người dùng nhập 1 mật khẩu cần kiểm tra (hoặc chọn chạy 1 bộ 10 mật khẩu mẫu). Máy chính **chỉ băm mật khẩu thành chuỗi mã hóa** (không gửi mật khẩu gốc) rồi đóng gói kèm **5 gói chiến thuật dò** gửi xuống cho các Máy phụ đua nhau giải song song.
3. **Dừng ngay khi có máy giải được (Gọi ngược 2 chiều):** Ngay khoảnh khắc 1 Máy phụ tìm ra mật khẩu, Máy chính lập tức gọi ngược lệnh **dừng khẩn cấp** xuống tất cả các Máy phụ còn lại để tiết kiệm tài nguyên.
4. **Tự chuyển giao khi có máy gặp sự cố (Chịu lỗi):** Nếu 1 Máy phụ bị tắt ngang (hoặc tắt cả máy ảo giữa chừng), Máy chính phát hiện mất tín hiệu sau ~3–4 giây, thu hồi đúng gói chiến thuật bị bỏ dở và **chuyển sang cho Máy phụ khác đang rảnh** chạy tiếp.
5. **Xếp hạng chiến thuật tốt nhất:** Sau một hoặc nhiều lần thử, Máy chính tổng hợp dữ liệu từ PostgreSQL để xếp hạng xem trong 5 chiến thuật: **cách nào giải được nhiều mật khẩu nhất, thời gian trung bình nhanh nhất, và tốc độ thử cao nhất**.

### Cách giải thích 2 nguyên tắc Java RMI (`Bài 8-2.pdf`) khi thầy hỏi vấn đáp:
- **Truyền theo tham trị (`Serializable` — "Bản photo gói việc"):** Gói chiến thuật dò (`CrackingStrategy` + `CrackTask`) cài đặt `Serializable`. Máy chính gửi bản sao dữ liệu/chiến thuật xuống cho Máy phụ tự chạy trên CPU của Máy phụ.
- **Truyền theo tham chiếu (`Remote` Callback — "Bộ đàm 2 chiều"):** Mỗi Máy phụ tự mở một đối tượng `WorkerCallback` và gửi tham chiếu lên Máy chính lúc đăng nhập. Nhờ đó Máy chính có thể chủ động gọi ngược xuống Máy phụ để **giao chiến thuật** (`assignTask`), **kiểm tra sống/chết** (`ping`), và **ra lệnh dừng ngay lập tức** (`abortTask`).

---

## 2. 5 Chiến thuật dò mật khẩu gọn nhẹ (kèm 1 mô hình tự học bằng Java)

Mọi Máy phụ đều dùng chung mã chương trình đóng gói (`worker.jar`) nên **máy nào cũng chạy được cả 5 chiến thuật**. Điều này đảm bảo khi 1 máy chết, bất kỳ máy nào còn sống đều nhận lại chiến thuật đó để làm tiếp được.

**Điểm nhấn huấn luyện mô hình gọn (100% thuần Java, không cần Python/GPU, train trong ~1 giây):**
- Máy chính đi kèm một tập dữ liệu mẫu (`data/sample_passwords.txt` gồm ~10.000 mật khẩu phổ biến công khai).
- Trước khi chạy kiểm thử, người dùng bấm **Huấn luyện mô hình (Train)** ngay trên Máy chính: chương trình đọc tập dữ liệu đó để tự đếm xác suất chữ nào hay đi sau 2 chữ trước (cho `MarkovModelStrategy`), **giữ mô hình trên RAM** rồi đóng gói đối tượng đã học (`Serializable`) gửi thẳng sang các Máy phụ qua Java RMI để đoán mật khẩu (không lưu nhồi vào PostgreSQL để giữ CSDL gọn đúng 3 bảng).

| STT | Tên lớp chiến thuật (`Serializable`) | Cách hoạt động (mỗi lớp chỉ ~50–80 dòng) | Ví dụ mật khẩu giải được |
| :--- | :--- | :--- | :--- |
| 1 | `KeyboardWalkStrategy` | Mô hình hóa bản đồ hàng/cột bàn phím, tự đi theo các đường lướt ngón tay ngang/dọc/chéo (kèm phím Shift) | `1qaz@WSX`, `qazwsx123`, `zaq12wsx` |
| 2 | `MarkovModelStrategy` *(có Train)* | Tự học xác suất chuyển tiếp ký tự bậc 2 từ tập dữ liệu mẫu, rồi tự sinh mật khẩu giống người đặt từ xác suất cao xuống thấp — đoán được cả mật khẩu **không có trong từ điển** | `nguyen2006`, `anhyeuem`, `khongbiet` |
| 3 | `PatternComboStrategy` | Ghép theo các khuôn cấu trúc người dùng hay đặt nhất (*Chữ hoa + Từ + Năm/Số + Ký tự đặc biệt*) | `VietNam@2026!`, `Admin#1234`, `Pass2025$` |
| 4 | `TargetedProfileStrategy` | Nhận vài từ khóa gợi ý của mục tiêu (tên, năm sinh, tên trường, biệt danh...) rồi tự phối hợp đảo ngược, viết tắt, thêm số & ký tự đặc biệt | `Cam@2006`, `vku_2026!`, `2006Cam` |
| 5 | `RuleMutationStrategy` | Biến đổi từ gốc theo tập quy tắc kiểu Hashcat (`a→@ / 4`, `e→3`, `i→1`, `o→0`, viết hoa chữ đầu, đảo chuỗi, thêm ký tự đặc biệt) — chạy ổn định ở **mọi chế độ số vòng băm** | `P@ssw0rd`, `Adm1n!`, `V1etn@m` |

### Tự kiểm tra lỗi nghiệp vụ đã xử lý trước:
- **Không dùng mạng nơ-ron sâu / Python và bỏ `RainbowTableStrategy`:** Bảng cầu vồng bị vô hiệu hóa khi tăng số vòng băm để demo chịu lỗi, còn mạng nơ-ron/Python nặng máy ảo và dễ lệch môn. Bộ 5 chiến thuật trên chạy ổn định ở mọi chế độ băm, nhẹ trên máy ảo 512MB RAM và dễ giải thích khi vấn đáp.
- **Tránh lỗi giải nhanh quá (< 0.05 giây) không kịp tắt máy ảo lúc demo:** Cho phép chọn **số vòng lặp băm SHA-256** ngay trên giao diện Máy chính (giống cơ chế Key Stretching thực tế):
  - *Chế độ nhanh (1 vòng hoặc 100 vòng):* Giải trong 0.5 – 3 giây (dùng khi chạy bộ 10 mật khẩu mẫu để xếp hạng).
  - *Chế độ demo chịu lỗi (1.500 – 3.000 vòng):* Kéo dài thời gian dò lên 10 – 25 giây để đủ thời gian bấm tắt ngang Máy phụ/máy ảo trước mặt thầy và quan sát chuyển giao trực tiếp.
- **Không bắt buộc lúc nào cũng phải mở đủ 5 Máy phụ:** Máy chính đặt 5 gói chiến thuật vào hàng đợi động (`ConcurrentLinkedQueue`). Mở 5 Máy phụ thì chạy song song cả 5 cùng lúc; mở 2–3 Máy phụ (hoặc bị tắt bớt) thì máy nào rảnh sẽ tự nhận nốt gói còn lại.

---

## 3. Kiến trúc hệ thống & Hợp đồng Java RMI (Gọn, chống Deadlock)

### 3.1. Mô hình triển khai Host ↔ Máy ảo (100% Offline)
- **Máy thật (Windows Host — IP Host-Only `192.168.56.1`):**
  - Chạy **Máy chính (Coordinator + RMI Registry `1099` + Coordinator Object `1100` + Giao diện Swing)**.
  - Chạy **PostgreSQL (`localhost:5432`)** — **CHỈ Máy chính kết nối CSDL**, Máy phụ không giữ mật khẩu hay thư viện DB.
  - Có thể chạy thêm **2–3 Máy phụ cục bộ** (`callbackPort`: `1201`, `1202`, `1203`).
- **1–2 Máy ảo Linux dòng lệnh nhẹ (512 MB – 1 GB RAM, card mạng Host-Only `192.168.56.101` / `.102`):**
  - Chạy **2–3 Máy phụ từ xa** bằng đúng 1 file `worker.jar` (`callbackPort`: `1201`, `1202`).
  - **Không dùng chế độ NAT** vì NAT chặn kết nối ngược từ Máy chính về Máy ảo.
  - **Phương án dự phòng:** Có sẵn file `.bat` mở 5 Máy phụ ngay trên máy thật nếu máy ảo gặp sự cố trước giờ thi.

### 3.2. Hai giao diện RMI (Tổng 7 hàm ngắn)

1. **`CoordinatorService extends Remote`** *(trên Máy chính — cổng cố định `1100`)*:
   - `LoginResult loginAndRegister(String username, String password, String workerName, WorkerCallback callback)`
     - Kiểm tra tài khoản/mật khẩu (băm SHA-256 + salt) trong PostgreSQL.
     - Gọi thử ngay `callback.ping()` để kiểm chứng kết nối 2 chiều (phát hiện sai IP hoặc bị tường lửa chặn trong dưới 2 giây ngay lúc mở app).
     - Cấp `workerId` + `sessionToken`, lưu danh sách Worker đang hoạt động.
   - `void heartbeat(String workerId, String sessionToken)` — Máy phụ gửi tín hiệu mỗi 1.5 giây (lưu trên RAM, **không ghi vào PostgreSQL**).
   - `void submitResult(String workerId, String sessionToken, TaskResult result)` — Máy phụ trả kết quả (kèm `jobId`, `strategyName`, `attemptNo`, `foundPassword`, `attemptsCount`, `durationMs`).
   - `void unregister(String workerId, String sessionToken)` — Đăng xuất sạch sẽ.

2. **`WorkerCallback extends Remote`** *(trên mỗi Máy phụ — cổng cố định `1201+`)*:
   - `String ping()` — Trả lời kiểm tra kết nối 2 chiều.
   - `boolean assignTask(CrackTask task)` — **Không chạy tính toán trực tiếp trên luồng RMI**; chỉ đẩy vào `ExecutorService` cục bộ rồi trả về ngay (< 5ms) để tránh deadlock và tránh timeout giả khi tác vụ chạy lâu 15–20 giây.
   - `void abortTask(String jobId)` — Bật cờ `AtomicBoolean cancelled = true` để vòng lặp dò mật khẩu dừng ngay trong < 20ms.

### 3.3. Cơ chế chống lỗi & đồng thời (Đã rà soát kỹ)
- **Không bao giờ giữ khóa `synchronized` khi gọi hàm RMI đi ra ngoài.**
- **Chống treo vô thời hạn khi tắt ngang máy ảo:** Gắn cờ timeout JVM `-Dsun.rmi.transport.tcp.responseTimeout=3000 -Dsun.rmi.transport.connectionTimeout=3000 -Dsun.rmi.transport.tcp.handshakeTimeout=3000`. Luồng kiểm tra nhịp tim trên Máy chính đánh dấu Máy phụ là `DEAD` nếu quá **4 giây** không thấy `heartbeat` (hoặc gặp `RemoteException`), lập tức đẩy lại các gói chiến thuật đang giao cho máy đó về hàng đợi với `attemptNo + 1`.
- **Chống sai lệch từ kết quả trễ (Fencing Token):** Mỗi lần giao việc mang mã `(jobId, strategyName, attemptNo)`. Nếu máy cũ sống lại gửi kết quả của `attemptNo` cũ hoặc của `jobId` đã kết thúc, Máy chính tự động bỏ qua.
- **Tương thích Java 21 LTS:**
  - Khởi động Registry bằng code `LocateRegistry.createRegistry(1099)` và giữ tham chiếu mạnh trong biến trường.
  - Tuyệt đối **không dùng** `rmic`, `RMISecurityManager`, hay `java.rmi.server.codebase`.
  - Mọi lớp `Serializable` đặt tường minh `private static final long serialVersionUID = 1L;`.
  - Biên dịch với `javac --release 17` (nếu máy ảo chạy JDK 17) hoặc đồng bộ JDK 21 trên cả Host và VM.
  - Gọi `UnicastRemoteObject.unexportObject(callback, true)` khi tắt Máy phụ để tiến trình Java thoát gọn, không kẹt tiến trình ngầm.

---

## 4. Cơ sở dữ liệu PostgreSQL (Chỉ 3 bảng gọn, rõ ràng)

Chỉ Máy chính kết nối tới PostgreSQL (tái sử dụng `LAB1\lib\postgresql-42.7.3.jar`, tự đọc `./db.properties` và tự chạy `CREATE TABLE IF NOT EXISTS` lúc khởi động):

1. **`users`** — Tài khoản đăng nhập của các Máy phụ (tạo sẵn `worker1`..`worker5` trong `schema.sql`):
   - `id`, `username` (UNIQUE), `password_hash`, `salt`, `display_name`, `created_at`
2. **`audit_jobs`** — Lịch sử từng phiên kiểm thử mật khẩu:
   - `job_id` (UUID/VARCHAR PK), `target_hash`, `hash_iterations`, `status` (`RUNNING`, `CRACKED`, `NOT_FOUND`, `ABORTED`), `found_password`, `winning_strategy`, `winning_worker_id`, `total_duration_ms`, `created_at`
3. **`strategy_runs`** — Chi tiết từng lần chạy chiến thuật (phục vụ xếp hạng và chứng minh chuyển giao khi lỗi):
   - `id` (SERIAL PK), `job_id` (FK), `strategy_name`, `worker_id`, `attempt_no`, `status` (`FOUND`, `EXHAUSTED`, `ABORTED`, `FAILED_REASSIGNED`), `attempts_count`, `duration_ms`, `speed_hps`, `created_at`

*(Bảng Xếp Hạng Chiến Thuật Tốt Nhất được truy vấn trực tiếp bằng `SELECT strategy_name, COUNT(...) ... GROUP BY strategy_name` từ bảng `strategy_runs` — không cần bảng tổng hợp thừa.)*

---

## 5. Cấu trúc mã nguồn & Giao diện (Dự kiến ~12–15 file gọn)

```text
d:\_Study\School\2026\LTM\CK\
├── lib\
│   └── postgresql-42.7.3.jar          # Copy từ LAB1 (chỉ dùng cho Máy chính)
├── database\
│   └── schema.sql                     # 3 bảng + 5 tài khoản worker mẫu
├── data\
│   └── sample_passwords.txt           # Tập ~10.000 mật khẩu mẫu để huấn luyện mô hình Markov
├── src\
│   ├── common\                        # Dùng chung cho Máy chính & Máy phụ (đóng vào worker.jar)
│   │   ├── Protocol.java              # Hằng số cổng, thuật toán băm SHA-256 lặp
│   │   ├── CoordinatorService.java    # Remote interface phía Máy chính
│   │   ├── WorkerCallback.java        # Remote interface gọi ngược phía Máy phụ
│   │   ├── CrackTask.java             # Serializable DTO gói công việc (kèm attemptNo)
│   │   ├── TaskResult.java            # Serializable DTO kết quả trả về
│   │   ├── LoginResult.java           # Serializable DTO kết quả đăng nhập (workerId + token)
│   │   └── NetworkUtils.java          # Liệt kê IP + tên card mạng (hỗ trợ Host-Only VM)
│   ├── strategy\                      # 5 gói chiến thuật Serializable (tách biệt hoàn toàn khỏi RMI/SQL/Swing)
│   │   ├── CrackingStrategy.java      # Interface Serializable: execute(targetHash, iterations, AtomicBoolean cancelled)
│   │   ├── MarkovTrainer.java         # Huấn luyện mô hình xác suất Markov bậc 2 (~1 giây, giữ trên RAM)
│   │   ├── KeyboardWalkStrategy.java
│   │   ├── MarkovModelStrategy.java
│   │   ├── PatternComboStrategy.java
│   │   ├── TargetedProfileStrategy.java
│   │   └── RuleMutationStrategy.java
│   ├── coordinator\                   # Máy chính (RMI Server + Scheduler + PostgreSQL + Swing)
│   │   ├── DBConnection.java          # Đọc ./db.properties, khởi tạo schema tự động
│   │   ├── AuditDAO.java              # CRUD + câu truy vấn xếp hạng 5 chiến thuật
│   │   ├── CoordinatorImpl.java       # Quản lý Worker, Heartbeat, hàng đợi động, Failover, Abort
│   │   └── CoordinatorGUI.java        # Swing 2 tab: (1) Kiểm thử & Giám sát trực tiếp, (2) Xếp hạng & Lịch sử
│   └── worker\                        # Máy phụ (chạy trên máy thật hoặc máy ảo qua worker.jar)
│       ├── WorkerCallbackImpl.java    # Nhận task bất đồng bộ + hỗ trợ abortTask() tức thì
│       └── WorkerMain.java            # CLI/khởi chạy (nhận --server-ip, --self-ip, --port, --user, --pass)
├── test\
│   └── AuditSystemTest.java           # Kiểm thử tự động (không cần JUnit): 5 chiến thuật + Abort + Failover
├── db.properties                      # Cấu hình PostgreSQL cục bộ
├── compile.bat                        # Biên dịch sạch + đóng gói dist\worker.jar
├── run_coordinator.bat                # Chạy Máy chính (chcp 65001, UTF-8, java có console log)
├── run_worker.bat                     # Chạy 1 Máy phụ (truyền IP & cổng)
└── run_5_workers_local_fallback.bat   # Dự phòng: mở nhanh 5 Máy phụ trên cùng 1 máy nếu máy ảo lỗi
```

### Giao diện Swing trên Máy chính (2 Tab gọn gàng, cập nhật qua `SwingUtilities.invokeLater`):
- **Tab 1 — Kiểm thử & Giám sát trực tiếp:**
  - Khu vực điều khiển: chọn IP card mạng bind, nút **Huấn luyện mô hình (từ file mẫu ~1–2 giây)**, nhập mật khẩu cần kiểm thử (hiển thị ngay chuỗi mã hóa SHA-256) + ô từ khóa gợi ý cá nhân (tên, năm sinh...), chọn chế độ băm (*Nhanh* / *Demo chịu lỗi*), nút **Kiểm thử 1 mật khẩu**, **Chạy bộ 10 mật khẩu mẫu**, **Dừng khẩn cấp**.
  - Bảng **Danh sách Máy phụ**: `WorkerID`, `Tài khoản`, `IP:Port`, `Trạng thái (ONLINE / BUSY / DEAD)`, `Chiến thuật đang chạy`.
  - Bảng **Tiến độ 5 Chiến thuật**: `Tên chiến thuật`, `Máy đang chạy`, `Lần thử (attempt)`, `Trạng thái`, `Thời gian (ms)`, `Tốc độ (thử/giây)`.
  - Khung **Nhật ký sự kiện trực tiếp**: in nổi bật các mốc quan trọng cho thầy xem (đăng nhập, giao chiến thuật, phát hiện tắt máy ảo → chuyển giao chiến thuật, tìm thấy mật khẩu → gửi lệnh dừng 4 máy còn lại).
- **Tab 2 — Xếp hạng Chiến thuật & Lịch sử:**
  - Bảng xếp hạng 5 chiến thuật lấy từ PostgreSQL: `Hạng`, `Chiến thuật`, `Số lần giải thành công`, `Tỉ lệ thắng (%)`, `Thời gian TB (ms)`, `Tốc độ TB (thử/giây)`.
  - Bảng lịch sử các phiên kiểm thử mật khẩu đã lưu.

---

## 6. Những giới hạn cố ý loại trừ (Non-Goals — Dùng trả lời khi thầy hỏi mở rộng)

- **Không tấn công hệ thống ngoài:** Chỉ kiểm thử trên chuỗi mã hóa do người dùng tự nhập vào để đánh giá độ yếu mật khẩu.
- **Không dùng GPU hay công cụ bẻ khóa ngoài (Hashcat):** Tự viết 100% bằng Java để chứng minh cơ chế phân tán qua Java RMI.
- **Không dùng tải lớp động (`codebase`/`RMISecurityManager`) hay `rmic`:** Đã bị loại bỏ/lỗi thời trên Java 21 LTS; đồng bộ lớp bằng `worker.jar`.
- **Không chịu lỗi khi Máy chính sập (Coordinator HA):** Chịu lỗi tập trung vào việc mất kết nối/tắt ngang Máy phụ; kết quả phiên kiểm thử được lưu bền vững vào PostgreSQL trên Máy chính.

---

## 7. Danh sách kiểm tra trước khi bắt tay vào code (Lần sau mở lên là làm ngay)

1. Kiểm tra `java -version` trên Windows Host (đang là Java 21) và trên máy ảo dự kiến dùng.
2. Tạo database `password_audit_db` trên PostgreSQL cục bộ (dùng sẵn `postgres` / `123` như `LAB1`).
3. Khi code xong, kiểm thử tự động toàn luồng bằng `AuditSystemTest` (chạy 5 chiến thuật, xác nhận dừng sớm khi 1 máy thắng, mô phỏng ngắt 1 máy giữa chừng để xác nhận tự chuyển giao).
4. Cấu hình card mạng **Host-Only** (`192.168.56.x`) trên máy ảo và mở dải cổng TCP `1099–1210` trên Windows Firewall (cả profile Public), copy `dist\worker.jar` sang máy ảo và chạy thử kịch bản demo hoàn chỉnh.
