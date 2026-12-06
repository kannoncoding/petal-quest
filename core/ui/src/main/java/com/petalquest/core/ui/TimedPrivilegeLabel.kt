package com.petalquest.core.ui

fun timedPrivilegeLabel(key:String,title:String,minutes:Int):String {
 if(minutes<=0) return title
 val name=when(key) {
  "whatsapp" -> "WhatsApp"
  "tv_30mins" -> "TV"
  "youtube_music" -> "YouTube Music"
  "youtube" -> "YouTube"
  else -> title
 }
 val duration=if(key=="whatsapp") "+$minutes" else "$minutes"
 return "$name · $duration min"
}
