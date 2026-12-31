package com.joeysretro.joey64.disks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DisksTest {
    private data class D(val name: String, val id: String?)
    private val sim = D("SimCity 64", "DSCJ")
    private val paint = D("Mario Artist: Paint Studio", "DMPJ")
    private val fzero = D("F-Zero X Expansion Kit", "EFZJ")
    private val doshin = D("Kyojin no Doshin", "DKDJ")
    private val all = listOf(sim, doshin, fzero, paint)

    private fun rows(now: D?, start: D = sim, disks: List<D> = all) = Disks.rows(disks, now, start, { it.id }, { it.name }).map { it.disk?.name to it.mark }

    @Test fun `the disk the game asks for comes first, the one in the drive isn't listed`() = assertEquals(
        listOf(paint.name to Disks.Mark.Asked, fzero.name to Disks.Mark.None, doshin.name to Disks.Mark.None, null to Disks.Mark.None), rows(sim))

    @Test fun `with another disk in, the one the game started from is at the top`() = assertEquals(
        listOf(sim.name to Disks.Mark.Start, fzero.name to Disks.Mark.None, doshin.name to Disks.Mark.None, null to Disks.Mark.None), rows(paint))

    @Test fun `an empty drive has nothing to take out`() = assertEquals(
        listOf(sim.name to Disks.Mark.Start, paint.name to Disks.Mark.Asked, fzero.name to Disks.Mark.None, doshin.name to Disks.Mark.None), rows(null))

    @Test fun `several asked for keep the order the game has them in`() {
        val com = D("Communication Kit", "DMBJ"); val talent = D("Talent Studio", "DMTJ"); val polygon = D("Polygon Studio", "DMGJ")
        assertEquals(listOf(paint.name, talent.name, polygon.name, sim.name, null), rows(com, com, listOf(com, sim, polygon, talent, paint)).map { it.first })
    }

    @Test fun `one disk alone can only come out`() = assertEquals(listOf(null to Disks.Mark.None), rows(sim, disks = listOf(sim)))

    @Test fun `a disk nobody knows asks for nothing`() = assertEquals(Disks.Mark.None, rows(D("x", null), D("x", null), listOf(D("x", null), paint)).first().second)

    @Test fun `the four characters are read from a full dump`() {
        val b = ByteArray(Disks.ID_AT + 8); "DKKJ".toByteArray().copyInto(b, Disks.ID_AT)
        assertEquals("DKKJ", Disks.idIn(b.inputStream()))
        assertNull(Disks.idIn(b.copyOf(Disks.ID_AT + 2).inputStream()))
        assertNull(Disks.idIn(ByteArray(10).inputStream()))
        assertEquals("????", Disks.idIn(ByteArray(Disks.ID_AT + 4).inputStream()))
    }

    @Test fun `disks go by their short name, two alike by the whole one`() = assertEquals(
        listOf("SimCity 64", "Randnet Disk (Japan) [b]", "Randnet Disk (Japan) (Rev 1) [b]"),
        Disks.titles(listOf("SimCity 64 (Japan)", "Randnet Disk (Japan) [b]", "Randnet Disk (Japan) (Rev 1) [b]")))

    @Test fun `a missing disk is named, an unknown one isn't`() {
        assertEquals("Mario Artist - Paint Studio", Disks.nameOf("DMPJ"))
        assertEquals("", Disks.nameOf("????"))
        assertEquals("", Disks.nameOf(null))
    }
}
