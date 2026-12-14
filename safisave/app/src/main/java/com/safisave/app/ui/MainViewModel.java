package com.safisave.app.ui;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.safisave.app.engine.ErrorMapper;
import com.safisave.app.engine.InfoFetcher;
import com.safisave.app.engine.MediaInfo;
import com.yausername.youtubedl_android.YoutubeDL;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Activity-scoped state shared by Home → format picker / playlist picker. */
public class MainViewModel extends AndroidViewModel {
    public enum Status { IDLE, LOADING, LOADED, ERROR }

    public static class InfoState {
        public final Status status;
        public final String url;
        public final MediaInfo info;
        public final String errorKind;
        public final String errorDetail;

        InfoState(Status status, String url, MediaInfo info, String errorKind, String errorDetail) {
            this.status = status;
            this.url = url;
            this.info = info;
            this.errorKind = errorKind;
            this.errorDetail = errorDetail;
        }
    }

    private final MutableLiveData<InfoState> state = new MutableLiveData<>(new InfoState(Status.IDLE, null, null, null, null));
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final AtomicInteger generation = new AtomicInteger();
    private volatile String currentProcess;

    public MainViewModel(@NonNull Application app) { super(app); }

    public LiveData<InfoState> state() { return state; }

    public MediaInfo currentInfo() {
        InfoState s = state.getValue();
        return s != null ? s.info : null;
    }

    public void fetch(String url) {
        cancelFetch();
        int gen = generation.incrementAndGet();
        state.setValue(new InfoState(Status.LOADING, url, null, null, null));
        String processId = InfoFetcher.INFO_PROCESS_PREFIX + gen;
        currentProcess = processId;
        executor.execute(() -> {
            try {
                MediaInfo info = InfoFetcher.fetch(getApplication(), url, processId);
                if (gen == generation.get()) state.postValue(new InfoState(Status.LOADED, url, info, null, null));
            } catch (Exception e) {
                if (gen != generation.get()) return;
                String msg = e.getMessage() != null ? e.getMessage() : e.toString();
                state.postValue(new InfoState(Status.ERROR, url, null, ErrorMapper.classify(msg), ErrorMapper.lastErrorLine(msg)));
            }
        });
    }

    public void cancelFetch() {
        String p = currentProcess;
        if (p != null) {
            try { YoutubeDL.getInstance().destroyProcessById(p); } catch (Throwable ignored) { }
        }
        generation.incrementAndGet();
    }

    public void reset() {
        cancelFetch();
        state.setValue(new InfoState(Status.IDLE, null, null, null, null));
    }

    @Override
    protected void onCleared() {
        cancelFetch();
        executor.shutdownNow();
    }
}
