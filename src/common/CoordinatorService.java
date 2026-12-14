package common;

import java.rmi.Remote;
import java.rmi.RemoteException;

public interface CoordinatorService extends Remote {
    LoginResult loginAndRegister(String username, String password, String workerName,
                                 String workerAddress, WorkerCallback callback) throws RemoteException;

    void heartbeat(String workerId, String sessionToken) throws RemoteException;

    void submitResult(String workerId, String sessionToken, TaskResult result) throws RemoteException;

    void reportProgress(String workerId, String sessionToken, String jobId, String strategyName,
                        int attemptNo, long attemptsCount, long elapsedMs, double speedHps) throws RemoteException;

    void unregister(String workerId, String sessionToken) throws RemoteException;
}
