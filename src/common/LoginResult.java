package common;

import java.io.Serializable;

public class LoginResult implements Serializable {
    private static final long serialVersionUID = 1L;

    private final boolean success;
    private final String workerId;
    private final String sessionToken;
    private final String message;

    public LoginResult(boolean success, String workerId, String sessionToken, String message) {
        this.success = success;
        this.workerId = workerId;
        this.sessionToken = sessionToken;
        this.message = message;
    }

    public boolean isSuccess() { return success; }
    public String getWorkerId() { return workerId; }
    public String getSessionToken() { return sessionToken; }
    public String getMessage() { return message; }
}
