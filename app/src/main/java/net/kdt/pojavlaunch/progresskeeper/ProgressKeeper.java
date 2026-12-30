package net.kdt.pojavlaunch.progresskeeper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Collections;

public class ProgressKeeper {
    private static final HashMap<String, List<ProgressListener>> sProgressListeners = new HashMap<>();
    private static final LinkedHashMap<String, ProgressState> sProgressStates = new LinkedHashMap<>();
    private static final List<Runnable> sChangeListeners = new ArrayList<>();
    private static final List<TaskCountListener> sTaskCountListeners = new ArrayList<>();

    public static synchronized void submitProgress(String progressRecord, int progress, int resid, Object... va) {
        ProgressState progressState = sProgressStates.get(progressRecord);
        boolean shouldCallEnded = resid == -1 && progress == -1;
        boolean shouldCallStarted = !shouldCallEnded && progressState == null;
        if(shouldCallEnded) {
            sProgressStates.remove(progressRecord);
            updateTaskCount();
        } else {
            if(shouldCallStarted) progressState = new ProgressState();
            // The very first notification must observe an initialized task, not a placeholder.
            progressState.progress = progress;
            progressState.resid = resid;
            progressState.varArg = va == null ? new Object[0] : va.clone();
            if(shouldCallStarted){
                sProgressStates.put(progressRecord,progressState);
                updateTaskCount();
            }
        }

        List<ProgressListener> progressListeners = sProgressListeners.get(progressRecord);
        if(progressListeners != null)
            for(ProgressListener listener : new ArrayList<>(progressListeners)) {
                    if(shouldCallEnded) listener.onProgressEnded();
                    else {
                        if(shouldCallStarted) listener.onProgressStarted();
                        listener.onProgressUpdated(progress, resid, va);
                    }
            }
        // View subscribers only queue a lightweight UI refresh; the snapshot is taken later.
        for(Runnable listener : new ArrayList<>(sChangeListeners)) listener.run();
    }

    /** Immutable snapshot of real active tasks, including tasks without legacy key observers. */
    public static final class TaskSnapshot {
        public final String key;
        public final int progress;
        public final int resource;
        private final Object[] args;
        private TaskSnapshot(String key, ProgressState state) {
            this.key = key; progress = state.progress; resource = state.resid;
            args = state.varArg == null ? new Object[0] : state.varArg.clone();
        }
        public Object[] arguments() { return args.clone(); }
    }

    public static synchronized List<TaskSnapshot> snapshot() {
        List<TaskSnapshot> copy = new ArrayList<>(sProgressStates.size());
        for(Map.Entry<String, ProgressState> item : sProgressStates.entrySet())
            copy.add(new TaskSnapshot(item.getKey(), item.getValue()));
        return Collections.unmodifiableList(copy);
    }

    public static synchronized void addChangeListener(Runnable listener) {
        if(!sChangeListeners.contains(listener)) sChangeListeners.add(listener);
    }
    public static synchronized void removeChangeListener(Runnable listener) { sChangeListeners.remove(listener); }

    private static synchronized void updateTaskCount() {
        int count = sProgressStates.size();
        for(TaskCountListener listener : new ArrayList<>(sTaskCountListeners)) {
            listener.onUpdateTaskCount(count);
        }
    }

    public static synchronized void addListener(String progressRecord, ProgressListener listener) {
        ProgressState state = sProgressStates.get(progressRecord);
        if(state != null && (state.resid != -1 || state.progress != -1)) {
            listener.onProgressStarted();
            listener.onProgressUpdated(state.progress, state.resid, state.varArg);
        }else{
            listener.onProgressEnded();
        }
        List<ProgressListener> listenerWeakReferenceList = sProgressListeners.computeIfAbsent(progressRecord, k -> new ArrayList<>());
        listenerWeakReferenceList.add(listener);
    }

    public static synchronized void removeListener(String progressRecord, ProgressListener listener) {
        List<ProgressListener> listenerWeakReferenceList = sProgressListeners.get(progressRecord);
        if(listenerWeakReferenceList != null) listenerWeakReferenceList.remove(listener);
    }

    public static synchronized void addTaskCountListener(TaskCountListener listener) {
        listener.onUpdateTaskCount(sProgressStates.size());
        if(!sTaskCountListeners.contains(listener)) sTaskCountListeners.add(listener);
    }
    public static synchronized void addTaskCountListener(TaskCountListener listener, boolean runUpdate) {
        if(runUpdate) listener.onUpdateTaskCount(sProgressStates.size());
        if(!sTaskCountListeners.contains(listener)) sTaskCountListeners.add(listener);
    }
    public static synchronized void removeTaskCountListener(TaskCountListener listener) {
        sTaskCountListeners.remove(listener);
    }

    /**
     * @return 当前任务集合内是否存在任务key
     */
    public static synchronized boolean containsProgress(String progressKey) {
        return sProgressStates.containsKey(progressKey);
    }

    /**
     * Waits until all tasks are done and runs the runnable, or if there were no pending process remaining
     * The runnable runs from the thread that updated the task count last, and it might be the UI thread,
     * so don't put long running processes in it
     * @param runnable the runnable to run when no tasks are remaining
     */
    public static void waitUntilDone(final Runnable runnable) {
        synchronized(ProgressKeeper.class){
            if(!sProgressStates.isEmpty()){
                // Register atomically with the emptiness check, so a finishing task cannot be missed.
                sTaskCountListeners.add(new TaskCountListener(){
                    @Override public void onUpdateTaskCount(int taskCount){
                        if(taskCount==0){
                            removeTaskCountListener(this);
                            runnable.run();
                        }
                    }
                });
                return;
            }
        }
        // Do not execute arbitrary caller code under the registry lock when already idle.
        runnable.run();
    }

    public static synchronized int getTaskCount() {
        return sProgressStates.size();
    }

    public static boolean hasOngoingTasks() {
        return getTaskCount() > 0;
    }
}
