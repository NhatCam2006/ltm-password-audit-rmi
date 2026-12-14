package common;

import java.rmi.Remote;
import java.rmi.RemoteException;

public interface WorkerCallback extends Remote {
    String ping() throws RemoteException;

    boolean assignTask(CrackTask task) throws RemoteException;

    void abortTask(String jobId) throws RemoteException;
}
