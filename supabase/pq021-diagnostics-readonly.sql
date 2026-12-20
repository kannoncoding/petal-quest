select to_regprocedure('public.reminder_review_action_before_pq010(uuid,uuid,text,uuid,date,text,integer,uuid,text)') is not null as removal_ready,
 to_regclass('petal_private.removed_routine_days') is not null as removal_table,
 strpos(pg_get_functiondef('public.reminder_review_action(uuid,uuid,text,uuid,date,text,integer,uuid,text)'::regprocedure),'removed_routine_days')>0 as removal_handler;
