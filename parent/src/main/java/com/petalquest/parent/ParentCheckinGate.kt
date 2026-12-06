package com.petalquest.parent

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** Minimal binding hints only; server permission is still required before display. */
internal data class ParentCheckinEnvelope(val recipient: String,val event: String,val family: String,val teen: String,
 val installation: String,val binding: String,val date: String,val expiresAt: Long) {
 fun matchesParent(userId:String,familyId:String,role:String,active:Boolean)=active && role=="parent" && recipient==userId && family==familyId
}
internal object ParentCheckinGate {
 const val TEXT="High pain levels today - please check in"
 fun parse(data:Map<String,String>,now:Long):ParentCheckinEnvelope?=runCatching {
  require(data["kind"]=="parent_checkin" && data["checkin_text"]==TEXT)
  val date=LocalDate.parse(data["local_date"])
  val zone=ZoneId.of("America/Costa_Rica")
  val end=date.plusDays(1).atStartOfDay(zone).toEpochSecond()
  val expiry=data["expires_at_epoch"]!!.toLong()
  require(date==Instant.ofEpochSecond(now).atZone(zone).toLocalDate() && expiry==end && now<expiry)
  fun id(key:String):String { val raw=data[key]!!;val value=UUID.fromString(raw).toString();require(raw.equals(value,true));return value }
  ParentCheckinEnvelope(id("recipient_user_id"),id("event_id"),id("family_id"),id("teen_id"),id("installation_id"),id("binding_id"),date.toString(),expiry)
 }.getOrNull()
}
