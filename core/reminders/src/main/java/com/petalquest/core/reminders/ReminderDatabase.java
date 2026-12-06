package com.petalquest.core.reminders;
import androidx.room.Database;
import androidx.room.RoomDatabase;
@Database(entities = {ReminderOccurrence.class, ReminderDelivery.class, PersonalReminderRule.class, PersonalReminderChange.class}, version = 2, exportSchema = false)
public abstract class ReminderDatabase extends RoomDatabase {
    public abstract ReminderDao reminders();
}
