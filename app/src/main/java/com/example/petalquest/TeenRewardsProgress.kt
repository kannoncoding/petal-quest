package com.example.petalquest

internal data class RemainingQuest(val id:String,val date:String,val weight:Double?,val status:String)
internal fun remainingMainQuests(tasks:List<RemainingQuest>,today:String,queuedIds:Set<String>,includeOptional:Boolean=false):Int? {
 val current=tasks.filter { it.date==today }.distinctBy { it.id }
 if(current.isEmpty()) return null
 return current.count { task ->
  val weight=task.weight
  val required=includeOptional || weight==null || !weight.isFinite() || weight<0 || weight>=5
  required && task.status !in setOf("pending","submitted","pending_review","approved","excused") && task.id !in queuedIds
 }
}
