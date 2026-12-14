# Đặc tả Lõi Lập trình Mạng: Java RMI & Cơ chế Callback 2 Chiều

Tài liệu này mô tả chính xác kiến trúc mạng, giao diện `Remote`, cơ chế truyền tham số `Serializable`, xử lý đa luồng, chịu lỗi và cấu hình cổng TCP được cài đặt thực tế trong mã nguồn dự án.

---

## 1. Tổng quan Kiến trúc Mạng & Cấu hình Cổng TCP

Hệ thống sử dụng **Java RMI** (chạy trên tầng vận chuyển TCP/IP thông qua giao thức JRMP), không sử dụng `rmic`, `rmiregistry.exe` rời bên ngoài, hay `RMISecurityManager`.

### 1.1. Các hằng số mạng cố định (`common/Protocol.java`, dòng 8–13)
| Hằng số | Giá trị | Vai trò |
| :--- | :--- | :--- |
| `REGISTRY_PORT` | `1099` | Cổng của RMI Registry nhúng trong JVM Máy chính (`LocateRegistry.createRegistry(1099)`) |
| `COORDINATOR_PORT` | `1100` | Cổng TCP cố định export đối tượng `CoordinatorImpl` (`super(Protocol.COORDINATOR_PORT)`) |
| `DEFAULT_WORKER_PORT` | `1201` | Cổng TCP mặc định export đối tượng `WorkerCallbackImpl` (truyền qua `--port` nếu mở nhiều Worker trên 1 máy) |
| `SERVICE_NAME` | `"PasswordAuditCoordinator"` | Tên dịch vụ đăng ký với Registry (`registry.rebind(...)`) |
| `HEARTBEAT_INTERVAL_MS` | `1500` ms | Chu kỳ Máy phụ gửi tín hiệu còn sống lên Máy chính |
| `WORKER_TIMEOUT_MS` | `4000` ms | Ngưỡng thời gian quá hạn để Máy chính đánh dấu Máy phụ là mất kết nối |

### 1.2. Timeout TCP tầng JVM (`run_coordinator.bat`, `run_worker.bat`)
Cả hai phía đều truyền tham số nội bộ của HotSpot JVM để tránh treo socket vô thời hạn khi máy bên kia mất mạng đột ngột:
- `-Dsun.rmi.transport.tcp.responseTimeout=3000`
- `-Dsun.rmi.transport.connectionTimeout=3000`
- `-Dsun.rmi.transport.tcp.handshakeTimeout=3000`

---

## 2. Hai nguyên tắc truyền tham số trong Java RMI

### 2.1. Truyền theo tham trị (`Serializable`)
Các lớp dữ liệu đóng gói (`LoginResult`, `CrackTask`, `TaskResult`) đều `implements Serializable` và khai báo tường minh `private static final long serialVersionUID = 1L;`.
- Khi truyền qua mạng, RMI tuần tự hóa (serialize) trạng thái các trường dữ liệu của đối tượng thành luồng byte gửi sang JVM đích.
- Cả Máy chính và Máy phụ đều phải có sẵn các lớp `.class` biên dịch tương thích (`dist/worker.jar` dùng chung gói `common`).

### 2.2. Truyền theo tham chiếu (`Remote` — Cơ chế Callback 2 chiều)
Hệ thống định nghĩa đúng **2 giao diện `Remote`**:

1. **Chiều Máy phụ → Máy chính (`common/CoordinatorService.java`, dòng 6–18):**
   - `LoginResult loginAndRegister(String username, String password, String workerName, String workerAddress, WorkerCallback callback)`
   - `void heartbeat(String workerId, String sessionToken)`
   - `void submitResult(String workerId, String sessionToken, TaskResult result)`
   - `void reportProgress(String workerId, String sessionToken, String jobId, String strategyName, int attemptNo, long attemptsCount, long elapsedMs, double speedHps)`
   - `void unregister(String workerId, String sessionToken)`

2. **Chiều Máy chính → Máy phụ (`common/WorkerCallback.java`, dòng 6–12):**
   - `String ping()` — kiểm tra kết nối 2 chiều ngay lúc đăng nhập.
   - `boolean assignTask(CrackTask task)` — giao gói công việc xuống Máy phụ.
   - `void abortTask(String jobId)` — ra lệnh dừng khẩn cấp tác vụ đang chạy.

---

## 3. Sơ đồ Tuần tự Luồng Mạng RMI 2 Chiều

```mermaid
sequenceDiagram
    participant W as Máy phụ (WorkerCallbackImpl :1201+)
    participant R as RMI Registry (:1099)
    participant C as Máy chính (CoordinatorImpl :1100)

    Note over W,C: Pha 1 - Đăng ký & Kiểm tra kết nối 2 chiều
    W->>R: lookup("PasswordAuditCoordinator")
    R-->>W: Trả về Stub của CoordinatorService
    W->>C: loginAndRegister(user, pass, name, addr, workerStub)
    C->>W: Gọi ngược workerStub.ping()
    W-->>C: "PONG:" + workerName
    C-->>W: LoginResult(success=true, workerId, sessionToken)

    Note over W,C: Pha 2 - Giao việc bất đồng bộ (không giữ khóa synchronized)
    C->>W: rmiPool -> workerStub.assignTask(CrackTask)
    W-->>C: Đẩy vào ExecutorService, trả về true ngay

    Note over W,C: Pha 3 - Duy trì sống & Báo tiến độ định kỳ
    loop Mỗi 1500 ms
        W->>C: heartbeat(workerId, sessionToken)
    end
    loop Tối thiểu mỗi 400 ms (trên progressExec riêng)
        W->>C: reportProgress(workerId, token, jobId, strategy, attemptNo, ...)
    end

    Note over W,C: Pha 4A - Hoàn thành & Dừng khẩn cấp các máy khác
    W->>C: submitResult(workerId, sessionToken, TaskResult)
    C->>W: rmiPool -> workerStub.abortTask(jobId)

    Note over W,C: Pha 4B - Mất kết nối (>4000 ms hoặc RemoteException)
    C->>C: checkHeartbeats() -> handleWorkerDeath() -> requeueTask(attemptNo + 1)
```

---

## 4. Cơ chế Đa luồng, Tránh Deadlock & Chịu lỗi

1. **Không giữ khóa khi gọi RMI ra ngoài (`CoordinatorImpl.java`, dòng 246–280, 313–380):**
   - Trong `dispatchAvailableTasks()` và `submitResult()`, Máy chính chỉ giữ `synchronized (this)` khi cập nhật trạng thái bộ nhớ, sau đó **thoát khỏi khối `synchronized`** rồi mới gửi `assignTask(...)` hoặc `abortTask(...)` thông qua `rmiPool` (`Executors.newCachedThreadPool()`). Điều này ngăn deadlock khi Máy phụ gọi ngược lại `reportProgress` hoặc `submitResult` trên luồng RMI khác.
2. **Không chặn luồng RMI trên Máy phụ (`WorkerCallbackImpl.java`, dòng 55–60):**
   - `assignTask(CrackTask task)` chỉ tạo cờ `AtomicBoolean(false)` đưa vào `cancelledJobs` (`ConcurrentHashMap`), đẩy tác vụ vào `ExecutorService` (`Executors.newSingleThreadExecutor()`), rồi trả về `true` ngay lập tức.
   - Khi nhận `abortTask(String jobId)` (dòng 63–69), Máy phụ bật cờ `AtomicBoolean` tương ứng thành `true` để luồng tính toán tự dừng.
3. **Báo tiến độ không chặn luồng tính toán (`WorkerCallbackImpl.java`, dòng 30, 80–90):**
   - Việc gọi `coordinator.reportProgress(...)` được giới hạn tối thiểu `400 ms`/lần và đẩy sang `progressExec` riêng biệt.
4. **Chống kết quả trễ / trùng lặp (Fencing) (`CoordinatorImpl.java`, dòng 290–297, 318–326):**
   - Mọi `reportProgress` và `submitResult` đều kiểm tra khớp `currentJobId`, `st.attemptNo == attemptNo` và `!st.finished`. Nếu Máy phụ cũ sống lại gửi kết quả của `attemptNo` cũ sau khi việc đã được chuyển giao, kết quả đó bị bỏ qua.
5. **Phát hiện chết & Chuyển giao (`CoordinatorImpl.java`, dòng 413–454):**
   - `heartbeatMonitor` (`ScheduledExecutorService`) quét mỗi `1000 ms`. Nếu `now - s.lastSeenMs > 4000` (hoặc gặp `RemoteException` khi gọi `assignTask`), `handleWorkerDeath()` xóa `WorkerSession`, ghi trạng thái `FAILED_REASSIGNED`, tăng `attemptNo + 1`, đẩy lại `CrackTask` vào `taskQueue` (`ConcurrentLinkedQueue`) và gọi `dispatchAvailableTasks()`.
6. **Giải phóng đối tượng RMI khi tắt (`CoordinatorImpl.java:119`, `WorkerCallbackImpl.java:120`):**
   - Gọi `UnicastRemoteObject.unexportObject(..., true)` và `shutdownNow()` các `ExecutorService` để tiến trình JVM thoát sạch, không bị treo bởi luồng RMI Reaper.

---

## 5. Những hạn chế & Lưu ý kỹ thuật thực tế trong mã nguồn hiện tại

1. **Thứ tự đặt `java.rmi.server.hostname` trên Máy chính (`CoordinatorImpl.java`, dòng 95–103 & `CoordinatorGUI.java`, dòng 392):**
   - Hàm tạo `CoordinatorImpl` gọi `super(Protocol.COORDINATOR_PORT)` (dòng 96) để export đối tượng ngay lúc khởi tạo; do đó `CoordinatorGUI` đặt `System.setProperty("java.rmi.server.hostname", bindIp)` **trước** khi gọi `new CoordinatorImpl(this)` để Stub luôn mang đúng IP đã chọn. Mọi nơi gọi `new CoordinatorImpl(...)` trực tiếp cần tuân thủ thứ tự tương tự.
2. **Không mã hóa tầng truyền tải:**
   - Hệ thống dùng socket TCP mặc định của RMI (không dùng `SslRMIClientSocketFactory`/TLS), chỉ phù hợp chạy thử nghiệm trong mạng LAN/Wi-Fi nội bộ.
3. **Coordinator là điểm lỗi đơn (SPOF):**
   - Cơ chế chịu lỗi chỉ xử lý trường hợp **Máy phụ** ngắt kết nối; nếu Máy chính tắt ngang thì phiên chạy hiện tại dừng theo.
4. **Phụ thuộc thuộc tính nội bộ của HotSpot JVM:**
   - Các cờ `-Dsun.rmi.transport.tcp.*` không thuộc API chuẩn `java.rmi.*` và phụ thuộc vào bản cài đặt JVM (HotSpot/Temurin).
5. **Yêu cầu mạng 2 chiều & Tường lửa:**
   - Vì Máy chính phải mở kết nối TCP ngược về cổng `1201+` của Máy phụ (`ping`, `assignTask`, `abortTask`), hai máy không thể chạy qua NAT 1 chiều và cần mở tường lửa cho dải cổng TCP `1099–1210`.

---

## 6. Danh sách tệp mã nguồn đi kèm trong gói

- `src_core/common/Protocol.java`: Hằng số cổng, tên dịch vụ, chu kỳ heartbeat/timeout.
- `src_core/common/CoordinatorService.java`: Remote interface phía Máy chính.
- `src_core/common/WorkerCallback.java`: Remote interface gọi ngược phía Máy phụ.
- `src_core/common/LoginResult.java`, `CrackTask.java`, `TaskResult.java`: Các lớp DTO `Serializable`.
- `src_core/common/NetworkUtils.java`: Liệt kê địa chỉ IPv4 theo card mạng.
- `src_core/coordinator/CoordinatorImpl.java`: Cài đặt RMI Server, Registry nhúng, Scheduler, Heartbeat monitor và Failover.
- `src_core/coordinator/CoordinatorListener.java`: Giao diện đẩy sự kiện từ lõi mạng lên UI.
- `src_core/coordinator/DBConnection.java`: Kết nối PostgreSQL trên Máy chính.
- `src_core/worker/WorkerCallbackImpl.java`: Cài đặt `WorkerCallback`, xử lý bất đồng bộ và `abortTask`.
- `src_core/worker/WorkerGUI.java`, `WorkerMain.java`: Điểm khởi chạy Máy phụ và vòng lặp gửi `heartbeat`.
- `scripts/run_coordinator.bat`, `scripts/run_worker.bat`: Kịch bản khởi chạy kèm các cờ timeout RMI và UTF-8.
