package com.madhesh.watchlink.protocol

import com.madhesh.watchlink.protocol.Directions.Arrow
import org.junit.Assert.*
import org.junit.Test

class MapsNoticeTest {
    @Test fun distancesInEveryUnit() {
        val seen = listOf("300 m", "300\u00A0m".replace('\u00A0', ' '), "1.2 km", "1,2 km", "1,200 ft", "0.5 mi", "100 yd", "In 50 m, turn left").map(MapsNotice::metres)
        assertEquals(listOf(300, 300, 1200, 1200, 366, 805, 91, 50), seen)
    }

    @Test fun timesAndNamesAreNotDistances() {
        for (t in listOf("5 min", "19:20", "Exit 12", "Mission Street", "4 mins left", "")) assertNull(t, MapsNotice.metres(t))
    }

    @Test fun titleAndTextTogether() {
        assertEquals(MapsNotice.Turn(Arrow.LEFT, 300, "Turn left onto Avinashi Rd"), MapsNotice.parse("300\u00A0m", "Turn left onto Avinashi Rd"))
        assertEquals(MapsNotice.Turn(Arrow.RIGHT, 80, "Turn right"), MapsNotice.parse("80 m · Turn right", null))
        assertEquals(MapsNotice.Turn(null, 200, "Trichy Rd"), MapsNotice.parse("200 m", "Trichy Rd"))
        assertNull(MapsNotice.parse("", " ")); assertNull(MapsNotice.parse(null, null))
    }

    /** As version 11.71 sends them. */
    @Test fun whatGoogleMapsReallySends() {
        assertEquals(MapsNotice.Turn(null, 644, "V4 / Watling St"), MapsNotice.parse("0.4 mi", "V4 / Watling St", null, null))
        assertEquals(MapsNotice.Turn(null, 0, "toward Burchard Cres"), MapsNotice.parse("0 yd", "toward Burchard Cres"))
        assertEquals(MapsNotice.Turn(null, null, "Burchard Cres"), MapsNotice.parse("", "Burchard Cres")); assertEquals(MapsNotice.Turn(null, null, "Rerouting..."), MapsNotice.parse("", "Rerouting...", ""))
    }

    @Test fun wordsBecomeArrows() {
        val said = mapOf("Turn left" to Arrow.LEFT, "Slight right onto Left Bank Rd" to Arrow.SLIGHT_RIGHT, "Sharp left" to Arrow.SHARP_LEFT, "Keep right at the fork" to Arrow.KEEP_RIGHT,
            "Make a U-turn" to Arrow.U_TURN, "At the roundabout, take the 2nd exit onto Right St" to Arrow.ROUNDABOUT, "Head north" to Arrow.STRAIGHT, "Continue onto NH 544" to Arrow.STRAIGHT,
            "Take the exit on the left" to Arrow.KEEP_LEFT, "Take the 2nd right" to Arrow.RIGHT, "towards Turn Left Lane" to null, "Wright Street" to null, "Left Bank Road" to null)
        for ((text, arrow) in said) assertEquals(text, arrow, MapsNotice.arrow(text))
    }
}

class MapsIconTest {
    private val clear = IntArray(1024) { if (it % 32 < 8) -1 else 0 }

    @Test fun thePictureIsKnownWhateverItsColour() {
        val key = MapsIcon.of(clear)!!
        assertEquals("ff000000".repeat(32), key)
        assertEquals(key, MapsIcon.of(IntArray(1024) { if (it % 32 < 8) 0xFF202020.toInt() else 0x10FFFFFF }))
        assertEquals(clear.map { it != 0 }, MapsIcon.dots(key))
    }

    @Test fun aFilledPictureIsReadFromItsColours() {
        assertEquals("00ffffff".repeat(32), MapsIcon.of(IntArray(1024) { if (it % 32 < 8) 0xFF006600.toInt() else -1 }))
        assertNull(MapsIcon.of(IntArray(1024))); assertNull(MapsIcon.of(IntArray(1024) { -1 }))
    }

    @Test fun mapsWithoutADirectionShowsADotAndStays() {
        val g = Guide()
        assertEquals(Guide.Step.Show(Arrow.NONE, 200), g.onMaps(null, 200, 0)); assertEquals(Guide.Step.Show(Arrow.LEFT, 200), g.onMaps(Arrow.LEFT, 200, 100))
        assertNull(g.onMaps(Arrow.LEFT, 200, 200_000)); assertNull(g.onTime(300_000))
    }
}
