package com.safisave.app.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface DownloadDao {
    @Insert
    long insert(DownloadEntity e);

    @Insert
    List<Long> insertAll(List<DownloadEntity> e);

    @Update
    void update(DownloadEntity e);

    @Delete
    void delete(DownloadEntity e);

    @Query("SELECT * FROM downloads WHERE id = :id")
    DownloadEntity get(long id);

    @Query("SELECT * FROM downloads WHERE status != 3 ORDER BY createdAt ASC, id ASC")
    LiveData<List<DownloadEntity>> observeQueue();

    @Query("SELECT * FROM downloads WHERE status = 3 ORDER BY completedAt DESC")
    LiveData<List<DownloadEntity>> observeHistory();

    @Query("SELECT * FROM downloads WHERE status = 0 ORDER BY createdAt ASC, id ASC")
    List<DownloadEntity> queued();

    @Query("SELECT COUNT(*) FROM downloads WHERE status IN (0, 1)")
    int activeCount();

    @Query("UPDATE downloads SET status = 0 WHERE status = 1")
    void requeueInterrupted();

    @Query("UPDATE downloads SET status = :status WHERE id = :id")
    void setStatus(long id, int status);

    @Query("UPDATE downloads SET progress = :progress WHERE id = :id")
    void setProgress(long id, float progress);

    @Query("DELETE FROM downloads WHERE status IN (4, 5)")
    void clearFinishedFailures();

    @Query("SELECT * FROM downloads WHERE status = 4 AND errorKind = 'network'")
    List<DownloadEntity> networkFailures();
}
