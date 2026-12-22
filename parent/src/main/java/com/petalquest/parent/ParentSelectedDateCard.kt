package com.petalquest.parent

import android.app.DatePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.petalquest.core.ui.PetalSectionCard
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun parentSelectedDateLabel(date: String): String {
 val selected=LocalDate.parse(date)
 val day=selected.dayOfMonth
 val suffix=if(day%100 in 11..13) "th" else when(day%10) { 1->"st";2->"nd";3->"rd";else->"th" }
 return selected.format(DateTimeFormatter.ofPattern("MMMM, EEEE ",Locale.ENGLISH))+day+suffix+" "+selected.year
}

/** Selected local day; navigation stays available when saved information is offline. */
@Composable
internal fun ParentSelectedDateCard(date: String,enabled: Boolean,label:String=parentSelectedDateLabel(date),
                                    details:@Composable ()->Unit={},onDate: (String)->Unit) {
 val context=LocalContext.current
 PetalSectionCard(modifier=Modifier.clickable(enabled=enabled) {
  val selected=LocalDate.parse(date)
  DatePickerDialog(context,{ _,year,month,day -> onDate(LocalDate.of(year,month+1,day).toString()) },selected.year,selected.monthValue-1,selected.dayOfMonth).apply { window?.let { com.petalquest.core.ui.applyScreenCapture(it) } }.show()
 }) {
  Text(label,style=MaterialTheme.typography.titleMedium)
  details()
 }
}
