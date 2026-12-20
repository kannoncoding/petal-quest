package com.petalquest.core.network

/** The same narrow gate wraps every general family RPC transport request. */
internal suspend fun <T> permittedFamilyRpc(name: String, request: suspend () -> T): T {
 require(name in setOf("send_task_reminder","list_task_reminders","list_reminder_reviews","reminder_review_action","list_parent_checkin_notices","get_vacation_preview","cancel_vacation_change","set_vacation_schedule","end_vacation_mode","list_school_items","school_item_action","register_family_device","unregister_family_device","list_family_notices","create_family","issue_parent_invite","issue_teen_pairing","accept_parent_invite","redeem_teen_pairing","create_occurrence","reconcile_occurrences","submit_occurrence","approve_submission","revoke_membership","issue_teen_replacement","register_device",
   "get_parent_cycle_prediction_history", "publish_teen_cycle_estimate", "get_parent_cycle_estimate", "get_parent_month_stats", "get_parent_health_month", "get_teen_rewards", "get_parent_rewards", "apply_parent_daily_rewards", "set_parent_privilege","set_phone_access","redeem_manual_reward","get_adventure_levels","deliver_adventure_benefit", "save_assigned_routine", "correct_occurrence", "offer_bonus", "submit_bonus", "review_bonus", "reverse_deduction", "save_reflection_note", "save_task_catalogue", "confirm_cash_outcome", "review_submission_checked", "get_parent_dashboard", "review_submission", "finalize_complete_day", "enter_deduction", "review_extra_outcome", "review_reward_request", "approve_reward_request", "save_catalogue_version", "resolve_day_appeal", "get_teen_dashboard", "materialize_teen_tasks", "request_reward", "cancel_reward_request", "request_extra_outcome", "request_day_appeal",
   "save_personal_reminder_share", "list_personal_reminder_shares",
   "authorize_parent_family_notice_display", "register_health_installation", "list_health_installations", "request_wipe", "list_pending_wipes", "claim_wipe", "acknowledge_wipe",
   "upsert_period_range","upsert_reviewed_period_range", "delete_period_range", "list_period_ranges", "submit_high_pain_checkin", "authorize_parent_checkin_display", "list_parent_checkins", "get_checkin_policy"))
 return request()
}
