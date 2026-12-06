package com.petalquest.core.reminders;
import androidx.room.*;
import java.util.List;
@Dao
public interface ReminderDao {
    @Query("SELECT * FROM personal_reminder_rules") List<PersonalReminderRule> rules();
    @Insert(onConflict = OnConflictStrategy.REPLACE) void putRule(PersonalReminderRule row);
    @Query("DELETE FROM personal_reminder_rules WHERE id = :id") void deleteRule(String id);
    @Query("DELETE FROM personal_reminder_rules WHERE shared = 0") void clearLocalRules();
    @Insert void queuePersonalChange(PersonalReminderChange change);
    @Query("SELECT * FROM personal_reminder_changes WHERE accountKey = :accountKey ORDER BY sequence LIMIT 1")
    PersonalReminderChange nextPersonalChange(String accountKey);
    @Query("UPDATE personal_reminder_changes SET dispatched = 1 WHERE accountKey = :accountKey AND sequence = :sequence")
    void markPersonalChangeDispatched(String accountKey, long sequence);
    @Query("SELECT EXISTS(SELECT 1 FROM personal_reminder_changes WHERE accountKey = :accountKey AND reminderId = :id AND action = 'create' AND dispatched = 0)")
    boolean hasUndispatchedPersonalCreate(String accountKey, String id);
    @Query("DELETE FROM personal_reminder_changes WHERE accountKey = :accountKey AND reminderId = :id")
    void clearPersonalChanges(String accountKey, String id);
    @Query("DELETE FROM personal_reminder_changes WHERE accountKey = :accountKey AND sequence = :sequence")
    void acknowledgePersonalChange(String accountKey, long sequence);
    @Query("SELECT * FROM reminder_occurrences") List<ReminderOccurrence> all();
    @Query("SELECT * FROM reminder_occurrences WHERE id = :id LIMIT 1") ReminderOccurrence get(String id);
    @Insert(onConflict = OnConflictStrategy.REPLACE) void put(ReminderOccurrence row);
    @Query("DELETE FROM reminder_occurrences WHERE id = :id") void delete(String id);
    @Query("DELETE FROM reminder_occurrences") void clear();
    @Insert(onConflict = OnConflictStrategy.IGNORE) long claim(ReminderDelivery row);
    @Query("SELECT COUNT(*) FROM reminder_delivery WHERE id = :id") int delivered(String id);
}
