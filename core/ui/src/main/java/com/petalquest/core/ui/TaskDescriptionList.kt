package com.petalquest.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun TaskDescriptionList(description: List<String>, modifier: Modifier = Modifier) {
    if (description.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        description.forEach { item ->
            Row(Modifier.fillMaxWidth()) {
                Text("•", Modifier.width(16.dp), style = MaterialTheme.typography.bodyMedium)
                Text(item, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
