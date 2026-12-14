package com.safisave.app.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface CommandDao {
    @Insert
    long insert(CommandTemplate t);

    @Update
    void update(CommandTemplate t);

    @Delete
    void delete(CommandTemplate t);

    @Query("SELECT * FROM command_templates ORDER BY name COLLATE NOCASE")
    LiveData<List<CommandTemplate>> observeAll();
}
