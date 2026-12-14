package com.safisave.app.service;

import android.content.Context;

import com.safisave.app.data.AppDatabase;
import com.safisave.app.data.DownloadEntity;

import java.util.List;

/** Entry point the UI uses to add and control jobs; the service does the actual work. */
public final class DownloadRepository {
    private DownloadRepository() {}

    public static void enqueue(Context context, DownloadEntity job) {
        Context app = context.getApplicationContext();
        job.status = DownloadEntity.QUEUED;
        job.createdAt = System.currentTimeMillis();
        AppDatabase.IO.execute(() -> {
            job.id = AppDatabase.get(app).downloads().insert(job);
            DownloadService.kick(app);
        });
    }

    public static void enqueueAll(Context context, List<DownloadEntity> jobs) {
        Context app = context.getApplicationContext();
        long now = System.currentTimeMillis();
        for (int i = 0; i < jobs.size(); i++) {
            jobs.get(i).status = DownloadEntity.QUEUED;
            jobs.get(i).createdAt = now + i; // keep the given order
        }
        AppDatabase.IO.execute(() -> {
            AppDatabase.get(app).downloads().insertAll(jobs);
            DownloadService.kick(app);
        });
    }

    public static void pause(Context c, long id) { DownloadService.control(c, DownloadService.ACTION_PAUSE, id); }
    public static void resume(Context c, long id) { DownloadService.control(c, DownloadService.ACTION_RESUME, id); }
    public static void cancel(Context c, long id) { DownloadService.control(c, DownloadService.ACTION_CANCEL, id); }
    public static void retry(Context c, long id) { DownloadService.control(c, DownloadService.ACTION_RETRY, id); }

    public static void remove(Context context, DownloadEntity job) {
        Context app = context.getApplicationContext();
        AppDatabase.IO.execute(() -> AppDatabase.get(app).downloads().delete(job));
    }

    public static void clearFailed(Context context) {
        Context app = context.getApplicationContext();
        AppDatabase.IO.execute(() -> AppDatabase.get(app).downloads().clearFinishedFailures());
    }
}
