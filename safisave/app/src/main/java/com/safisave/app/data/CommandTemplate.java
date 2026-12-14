package com.safisave.app.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** A saved set of raw yt-dlp flags for the "custom command" screen. */
@Entity(tableName = "command_templates")
public class CommandTemplate {
    @PrimaryKey(autoGenerate = true)
    public long id;
    @NonNull public String name = "";
    @NonNull public String args = "";
}
