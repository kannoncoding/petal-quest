package com.petalquest.core.ui
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class NatalieTest {
    @Test fun stagesAndOverrides() {
        for (level in 0..6) assertEquals(level,natalieStage(90,level,false))
        assertEquals(6,natalieStage(90,7,false))
        assertEquals(7,natalieStage(91,6,false))
        assertEquals(8,natalieStage(100,6,true))
    }
    @Test fun mainOnly() {
        val data=JSONObject("""{"tasks":[
        {"id":"a","local_date":"d","points_snapshot":5,"status":"excused"},
        {"id":"b","local_date":"d","points_snapshot":2,"status":"approved"},
        {"id":"c","local_date":"d","points_snapshot":12,"status":"pending"},
        {"id":"e","local_date":"d","points_snapshot":12,"status":"approved"}],
        "occurrence_corrections":[{"occurrence_id":"e","outcome":"rejected"}]}""")
        assertEquals(1, mainQuestCount(data,"d"))
        assertEquals(2, mainQuestCount(data,"d",true))
    }
}
