package com.petalquest.core.reminders;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "personal_reminder_changes",
        indices = {@Index(value = {"accountKey", "sequence"}), @Index(value = {"accountKey", "reminderId"})})
public class PersonalReminderChange {
    @PrimaryKey(autoGenerate = true) public long sequence;
    @NonNull public String accountKey = "";
    @NonNull public String reminderId = "";
    @NonNull public String action = "";
    public boolean dispatched;
    @NonNull public String payload = "";
}
