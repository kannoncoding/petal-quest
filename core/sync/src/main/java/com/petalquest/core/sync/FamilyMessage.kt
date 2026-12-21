package com.petalquest.core.sync

internal fun familyMessage(topic:String,name:String,outcome:String,kind:String,parent:Boolean):String {
    val who=name.trim().takeUnless { it.isBlank() || it=="null" || it.any(Char::isISOControl) }?.take(48) ?: "Your teen"
    val fallback="Open Petal Quest to see a family update."
    return if(parent) when(topic) {
        "submission.pending" -> "$who submitted a task. Please review it."
        "submission.resubmitted" -> "$who resubmitted a task. Please review it again."
        "reward.requested" -> "$who requested a reward. Review the request."
        "extra_outcome.requested" -> when(kind) {
            "achievement" -> "$who submitted an achievement for review."
            "privilege" -> "$who requested a privilege. Review the request."
            else -> fallback
        }
        "school.item_saved" -> "$who added a school reminder."
        "personal_reminder.created" -> "$who added a personal reminder."
        else -> fallback
    } else when(topic) {
        "submission.approved" -> "Your quest was approved!"
        "submission.reviewed" -> when(outcome) {
            "approved" -> "Your quest was approved!"
            "returned" -> "A quest was returned. Check the feedback and try again."
            "rejected" -> "A quest was marked as failed. Check your quests."
            else -> "A quest was reviewed. Check your quests."
        }
        "day.finalized" -> "Your daily result is ready. See how you did."
        "task.assigned" -> "New quests are ready. Check your quest list."
        "task.reminder" -> "A parent sent a quest reminder. Check your quests."
        "routine.updated" -> "Your reminders changed. Check your schedule."
        "school.item_saved" -> "A school reminder changed. Check your reminders."
        "bonus.offered" -> "A new bonus quest is available."
        "bonus.reviewed" -> "Your bonus quest was reviewed."
        "parent.action_recorded" -> when(outcome) {
            "approved" -> "Your request was approved. Check Rewards."
            "cancelled" -> "Your request was cancelled. Check Rewards."
            "fulfilled" -> "Your reward was marked as delivered."
            "rejected" -> "Your request was declined. Check Rewards."
            else -> "Your request was updated. Check Rewards."
        }
        "appeal.resolved" -> "Your appeal was reviewed. Check your daily result."
        "catalogue.updated" -> "Your family updated the catalogue."
        "reward.reviewed" -> "Your reward request was reviewed."
        "occurrence.corrected" -> "A quest was updated. Check your progress."
        "deduction.reversed" -> "A deduction was reversed. Check your progress."
        "reflection.updated" -> "Your shared reflection was updated."
        else -> fallback
    }
}

internal fun noticeDestination(topic:String,original:String,parent:Boolean):String {
    if(!parent) return original
    return when(topic) {
        "extra_outcome.requested","reward.requested" -> "rewards"
        "personal_reminder.created","school.item_saved" -> "routines"
        else -> original
    }
}
