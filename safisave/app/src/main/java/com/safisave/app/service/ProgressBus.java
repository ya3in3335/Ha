package com.safisave.app.service;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.safisave.app.engine.Progress;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Live progress of running jobs, kept in memory so the UI can update many times per second
 * without writing to the database on every console line.
 */
public final class ProgressBus {
    private ProgressBus() {}

    private static final ConcurrentHashMap<Long, Progress> current = new ConcurrentHashMap<>();
    private static final MutableLiveData<Map<Long, Progress>> live = new MutableLiveData<>(new HashMap<>());

    public static LiveData<Map<Long, Progress>> observe() { return live; }

    public static void post(long jobId, Progress p) {
        current.put(jobId, p.copy());
        live.postValue(new HashMap<>(current));
    }

    public static void clear(long jobId) {
        current.remove(jobId);
        live.postValue(new HashMap<>(current));
    }
}
