package com.example.petalquest

import com.petalquest.core.ui.orderedTaskPresentation
import org.json.JSONObject

/** Display only: snapshot values remain untouched. */
internal fun trackerOrderedTasks(tasks: List<JSONObject>): List<JSONObject> = orderedTaskPresentation(tasks)
