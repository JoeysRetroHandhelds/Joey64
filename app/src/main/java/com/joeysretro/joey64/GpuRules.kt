package com.joeysretro.joey64

/**
 * The GPU-specific choices in one place (README order item 15, item 38's proposals a, b, c and e; 2026-11-06):
 * the GPU's family, the driver Auto picks for it, the settings that differ by GPU, and the start-up trial that
 * steps Auto's driver + renderer down on a GPU where they never draw. Pure logic, so GpuRulesTest pins what
 * the four GPUs we run get (Adreno 740 Thor/Portal, 830 Odin 3, 722 Duo, Mali-G52 Flip).
 */
object GpuRules {
    enum class Vendor { ADRENO, MALI, OTHER }

    /** [Family.rk3568]: [soc] is Build.SOC_MODEL (null before Android 12), [vk13] what the phone's own driver reports. */
    fun rk3568(soc: String?, vk13: Boolean) = vk13 && soc.equals("RK3568", ignoreCase = true)

    /**
     * model: the Adreno's number (740) or the Mali-G number (615), 0 when not known; source: where it came from, for the log;
     * rk3568: Android names the chip RK3568 and its own driver reports Vulkan 1.3 or later ([rk3568]; false when it wasn't asked).
     */
    data class Family(val vendor: Vendor, val model: Int, val name: String, val source: String = "", val rk3568: Boolean = false) {
        override fun toString() = when (vendor) {
            Vendor.ADRENO -> if (model > 0) "Adreno $model (from the $source)" else "Adreno, model not known"
            Vendor.MALI -> if (model > 0) "Mali-G$model" else "Mali"
            Vendor.OTHER -> "not Adreno or Mali"
        } + if (name.isNotEmpty()) " [$name]" else ""
    }

    /**
     * Qualcomm's marketing names in the Vulkan name, to a model (README item 38: "Adreno (TM) A12" is a 613). A32 is the
     * Snapdragon G3x Gen 2's (SG8275): chip 0x43050a00, Mesa's FDA32 in the 740 family (report 774, AYANEO Pocket S:
     * Pokemon Snap at 59.4 fps on Turnip Gen8, 2026-12-05). The G2 Gen 2's Qualcomm driver says "Adreno (TM) 22"
     * (SG6275P: Retroid Pocket G2, report 924; RG DDS), where Turnip names the same GPU "Adreno 735": a 735, so the
     * driver choice and the system driver's settings follow the same family as the Turnip run does. The TG4070's
     * (SG6150) says "Adreno (TM) A21", where Turnip says "Adreno 710" (2026-12-24).
     */
    private val MARKETING = mapOf("A12" to 613, "A32" to 740, "22" to 735, "A21" to 710)

    /**
     * Marketing names whose model is a tested one ([tested]) but which no test device of ours has (audit 0.2.13 S3):
     * the A32 counts as a 740 for the per-game rules, but Auto's pick there isn't measured (report 774 ran only Turnip
     * Gen8), so the start-up trial and the speed check still run on it.
     */
    private val UNTESTED_MARKETING = setOf("A32")

    /** The marketing name in the Vulkan name ("A32" in "Adreno (TM) A32"), or null when it has a plain number. */
    private fun marketingName(f: Family): String? =
        Regex("""Adreno \(TM\) (\w+)""").find(f.name)?.groupValues?.get(1)?.takeIf { it.firstOrNull()?.isLetter() == true }

    /**
     * vendorId: the Vulkan vendor (0x5143 Qualcomm, 0x13B5 Arm, 0 not known); vkName: the Vulkan device name; kgslModel:
     * /sys/class/kgsl/kgsl-3d0/gpu_model ("Adreno740v2"), when readable. The number in the Vulkan name wins, so the GPUs
     * already run keep what they had; kgsl, then the marketing names, only fill in a name without one.
     */
    fun family(vendorId: Int, vkName: String, kgslModel: String?): Family {
        if (vendorId == 0x5143 || "Adreno" in vkName) {
            Regex("""Adreno \(TM\) (\d{3})""").find(vkName)?.let { return Family(Vendor.ADRENO, it.groupValues[1].toInt(), vkName, "Vulkan name") }
            Regex("""Adreno\D{0,8}(\d{3})""").find(kgslModel.orEmpty())?.let { return Family(Vendor.ADRENO, it.groupValues[1].toInt(), vkName, "kgsl gpu_model") }
            // Mr Purple's PurpleVK names the GPU without "(TM)": "PurpleVK-public Adreno 610 (git-62ac221a33)" (2026-12-07
            // reports), and Turnip Gen8 "Adreno 830v1". After kgsl, so a readable gpu_model still wins as before.
            Regex("""Adreno (\d{3})""").find(vkName)?.let { return Family(Vendor.ADRENO, it.groupValues[1].toInt(), vkName, "Vulkan name") }
            Regex("""Adreno \(TM\) (\w+)""").find(vkName)?.groupValues?.get(1)?.let { MARKETING[it] }
                ?.let { return Family(Vendor.ADRENO, it, vkName, "marketing name") }
            // Turnip names the A635 family (642L, 643, 7c+ Gen 3, 8c Gen 3: Mesa freedreno_devices.py) "Adreno 7c+ Gen 3" or
            // "Adreno 8c Gen 3" with no model number (report 1361, Galaxy A52s SM7325, 2026-12-08: the system driver's 642L
            // had picked the 600-649 rule). After kgsl, so a readable gpu_model still wins.
            if (Regex("""Adreno [78]c\+? Gen 3""").containsMatchIn(vkName)) return Family(Vendor.ADRENO, 635, vkName, "Mesa name")
            return Family(Vendor.ADRENO, 0, vkName)
        }
        if (vendorId == 0x13B5 || "Mali" in vkName)
            return Family(Vendor.MALI, Regex("""Mali-G(\d+)""").find(vkName)?.groupValues?.get(1)?.toInt() ?: 0, vkName, "Vulkan name")
        return Family(Vendor.OTHER, 0, vkName)
    }

    /**
     * The drivers Joey64 bundles (assets/drivers/[asset], listed in devtools/drivers/bundled.json) and the system's.
     * [id] is what Settings › Video › GPU driver stores and the `device` pref "driver" says; [shown] is the trial card's
     * and the picker's name; [minSdk] is the driver's own (its meta.json), below which it is never tried. All are Mesa
     * builds (MIT) or malisx2 (MIT): Qualcomm's own drivers can't be bundled (2026-11-15,
     * from his Snapdragon and Mali driver pages).
     */
    enum class Driver(val id: String, val asset: String?, val shown: String, val minSdk: Int = 0, val mali: Boolean = false,
                      /** Its .so has 4 KB-aligned LOAD segments, so a phone with 16 KB pages can't load it (checked 2026-11-30). */
                      val pages4k: Boolean = false,
                      /**
                       * Its code uses ARMv8.1 LSE atomics (ldset, cas...) without asking the CPU first, so on an ARMv8.0 CPU
                       * (Cortex-A53/A73: Snapdragon 662/680, Helio...) it dies with SIGILL the moment it runs. Checked
                       * 2026-12-02 with llvm-objdump on every bundled driver: Apex has 166 such instructions inline; the
                       * others have them only in the compiler's __aarch64_* helpers, which check the CPU (report 528,
                       * AIR X, Adreno 610: Apex picked in Settings, SIGILL at its `ldsetal`).
                       */
                      val needsLse: Boolean = false) {
        // faux123, R2, Balemuni Apex, Mr Purple T30, Turnip Duo and K11MCH1 were taken out 2026-12-05 ():
        // in 1,828 Auto sessions from 427 installs Auto never ran any of them (only players' own picks, 67 plays),
        // and they were ~87 MB of the APK. A Settings pick of one of them now runs as Auto (MainActivity.setupGpu).
        TURNIP("turnip", "libvulkan_freedreno.so", "Turnip Gen8"),
        // T19 (2025, Mesa 25.1): the build that showed 8-bit storage on the Adreno 650 and ran parallel-RDP there (RP Mini V2
        // and Flip 2 testers 2026-11-08); T30 shows none on the 650 (RP Mini V2 log 2026-11-16). 2026-11-16.
        // Mr Purple T19 and TurnipZ taken out 2026-12-10: since 0.2.14 Auto ran neither (our Turnip first on the
        // 610-690, 0 fallbacks); TurnipZ was only ever the fallback when the system driver drew black on a 619/630.
        // The saved id stays the same across bundled builds. The versioned path identifies the build in reports.
        JOEY64("joey64", "joey64-015/libvulkan_freedreno.so", "Joey64 Turnip"),
        MALISX2("malisx2", "malisx2/libvulkan_malisx2.so", "malisx2", mali = true),
        SYSTEM("system", null, "The phone's own driver");

        companion object {
            /** Old ids still found in saved settings and remote lists, by the id they became. */
            val LEGACY = mapOf("armsx2" to "joey64", "joey64-009" to "joey64", "joey64-013" to "joey64")
            fun canonical(id: String?): String? = LEGACY[id] ?: id
            fun byId(id: String?): Driver? = canonical(id).let { c -> entries.firstOrNull { it.id == c } }
        }
    }

    /**
     * Drivers picked in Settings › Video › GPU driver that didn't work on this device (drvnote mockup
     * 2026-11-15): the `device` pref "driver_failed", "<install>|<id>:<why>,<id>:<why>", [LOAD] it didn't load, [PRDP]
     * it loaded without what parallel-RDP needs. Only this install's count, so an update tries them again.
     */
    const val LOAD = "load"
    const val PRDP = "prdp"
    /** The driver needs a newer CPU than this one ([Driver.needsLse] on a CPU without LSE atomics): never loaded. */
    const val CPU = "cpu"
    /**
     * The driver needs a newer Android than this one ([Driver.minSdk] above the device's SDK): never loaded.
     */
    const val OS = "os"

    /** Whether [d] can run on this Android ([sdk] = Build.VERSION.SDK_INT). */
    fun runsOnOs(d: Driver, sdk: Int): Boolean = sdk >= d.minSdk

    /** The Android version a [sdk] level first shipped as, for "needs Android 15 or newer". */
    fun androidName(sdk: Int): String = when {
        sdk >= 33 -> (sdk - 20).toString()
        sdk == 32 || sdk == 31 -> "12"
        sdk == 30 -> "11"
        sdk == 29 -> "10"
        else -> "9"
    }

    fun failedPicks(pref: String?, install: String): Map<String, String> {
        val (inst, rest) = pref?.split('|', limit = 2)?.takeIf { it.size == 2 } ?: return emptyMap()
        if (inst != install) return emptyMap()
        // At the last ':' (audit 0.2.9 H1): a user driver's id is "user:<key>", so a split at every ':' dropped it and
        // the game screen restarted on that driver forever.
        return rest.split(',').mapNotNull { e -> val i = e.lastIndexOf(':'); if (i > 0 && i < e.length - 1) e.take(i) to e.substring(i + 1) else null }.toMap()
    }

    fun withFailedPick(pref: String?, install: String, id: String, why: String): String =
        (failedPicks(pref, install) + (id to why)).entries.joinToString(",", prefix = "$install|") { "${it.key}:${it.value}" }

    /** [why] in English, for the log lines. */
    fun failedLabel(why: String?): String? = when (why) { LOAD -> "Didn't load"; PRDP -> "Can't run parallel-RDP"; CPU -> "Needs a newer CPU"; OS -> "Needs a newer Android"; else -> null }

    /** The picker's words for [why] (Settings › Video › GPU driver). */
    @androidx.annotation.StringRes
    fun failedRes(why: String?): Int? = when (why) {
        LOAD -> R.string.driver_failed_load; PRDP -> R.string.driver_failed_prdp; CPU -> R.string.driver_failed_cpu; OS -> R.string.driver_failed_os; else -> null
    }

    fun failedText(words: com.joeysretro.joey64.launcher.text.Words, why: String?): String? = failedRes(why)?.let { words.get(it) }

    /** Whether [d] can run on this CPU: [lse] is the CPU's LSE atomics ([CpuFeatures.lse]). */
    fun runsOnCpu(d: Driver, lse: Boolean): Boolean = !d.needsLse || lse

    /** A choice and the rule that made it, for the log (item 38 e: a tester's report shows which rule picked). */
    data class Pick<T>(val value: T, val rule: String)

    /**
     * The drivers Auto tries on this GPU, best first (2026-11-15: a new user on an untested device should
     * end up on GLideN64 as rarely as possible). The start-up trial ([GpuTrial]) gives each one try with
     * parallel-RDP; after the last, GLideN64 on the system driver. The first is [autoDriver]'s pick, the
     * fastest measured on that GPU (2026-11-15). Drivers whose [Driver.minSdk] is above [sdk] are left out.
     */
    /** [pageSize] is the device's memory page size: on 16 KB pages a driver built for 4 KB ones ([Driver.pages4k]) is left out. */
    fun chain(f: Family, sdk: Int, upscale: Int = 1, pageSize: Long = 4096, lse: Boolean = true): Pick<List<Driver>> {
        val first = autoDriver(f, upscale)
        val rest: List<Driver> = when {
            // Adreno 8xx: the stock driver runs parallel-RDP (Odin 3: 82/82 at every resolution), then Turnip. Order by the
            // 2026-11-15 smoke bench (o3p-dz, Odin 3 Portal, 8 games uncapped): Gen8, faux123 and ARMSX2 even; R2 left out (it
            // draws faint noise there, drvwhich o3p-which); Apex and
            // Mr Purple about half speed, so last
            f.vendor == Vendor.ADRENO && f.model in 800..899 -> listOf(Driver.TURNIP, Driver.JOEY64)
            // Adreno 6xx: since the core's fallback for GPUs without 8-/16-bit storage (2026-11-21) every driver runs
            // parallel-RDP, so the order is by speed (1x uncapped, games 01/12/23/59). Retroid Pocket 5 (650): TurnipZ
            // 0.4.0 522/243/214/344 fps, ARMSX2 483/237/221/336, faux123 431/218/206/302, Gen8 424/228/212/304, Mr Purple
            // T19 245/192/161/113, T30 253/197/167/108. RG 55G1 (613): bundled TurnipZ 0.3.0 68/52/58/52, 0.4.0
            // 76/53/60/60, system 60/38/50/51; Gen8, T30 and faux123 don't start there (the trial steps past them).
            // But the 610-640 keep the system driver first: on the 613 TurnipZ 0.3.0 and 0.4.0 both lost the GPU mid-game
            // in DK64, Paper Mario, Perfect Dark and Conker (short compat 17/21; the system driver 21/21), which the
            // trial, deciding at the first picture, can't catch.
            // The 613 itself: our Turnip (ours004, ours007 from 2026-12-08, ours009 with host memory import from 2026-12-11, bundled as ARMSX2) first since 2026-11-24: short list + Mario Party 3
            // 22/22 with no lost-GPU line (od-55g), 10-minute plays of those four games alive with 0 lost-GPU, hang or
            // crash lines (long613-55g), 1.25x the system driver uncapped (k819b)
            // The rest of the 610-640 the same since 2026-12-01: players' reports 250/251 (moto
            // g34, Adreno 619: system driver Conker 11-33 emu fps, then failed as black; TurnipZ 53.6) and 259-261 (AIR X,
            // Adreno 610: system GoldenEye 26-31 fps with present 15-22 ms; R2 and Gen8 slower); our Turnip never tried there
            f.vendor == Vendor.ADRENO && f.model in 600..649 -> listOf(Driver.JOEY64, Driver.SYSTEM, Driver.TURNIP)
            // The 650-690: ARMSX2 first since 2026-11-22: TurnipZ draws coloured specks at the top of the picture at 1x
            // (Elise's file select, DK64, GoldenEye, Conker on the Retroid Pocket 5)
            // ARMSX2 none, within 3% of its speed (drv650-rp5: 582/361/293/348/255 fps against
            // TurnipZ 598/361/299/350/251, games 01/12/23/59/81), short compat 21/21 at 1x (armsx2c-rp5)
            f.vendor == Vendor.ADRENO && f.model in 650..699 -> listOf(Driver.JOEY64, Driver.TURNIP, Driver.SYSTEM)
            f.vendor == Vendor.ADRENO && (f.model in 700..799 || f.model == 0) -> listOf(Driver.TURNIP, Driver.SYSTEM)
            f.vendor == Vendor.ADRENO -> listOf(Driver.SYSTEM)
            f.vendor == Vendor.MALI -> listOf(Driver.SYSTEM, Driver.MALISX2)
            else -> emptyList()
        }
        val list = (listOf(first.value) + rest).distinct().filter { sdk >= it.minSdk && !(it.pages4k && pageSize > 4096) && runsOnCpu(it, lse) }
        return Pick(list, first.rule + if (list.size > 1) ", then " + list.drop(1).joinToString(", ") { it.shown } else "")
    }

    /**
     * The name the trial and the speed check keep [gpuName]'s levels under at [upscale]. A level is a place in the chain, so
     * a resolution whose chain starts with another driver than 1x's keeps its own.
     */
    fun trialKey(gpuName: String, f: Family, upscale: Int): String {
        val first = autoDriver(f, upscale).value
        return if (first == autoDriver(f).value) gpuName else "$gpuName@${first.id}"
    }

    /** The GPU's name in a [trialKey]. */
    fun trialGpu(key: String): String {
        val at = key.lastIndexOf('@')
        return if (at > 0 && Driver.byId(key.substring(at + 1)) != null) key.substring(0, at) else key
    }

    /**
     * The chain's driver for a start whose renderer the user picked with Driver on Auto: [trialLevel], the one the trial
     * settled on. Past the chain's end (no driver drew, Auto runs GLideN64) the first one, as Auto has none to give.
     */
    fun pickedRendererLevel(trialLevel: Int?, drivers: Int): Int = trialLevel?.takeIf { it in 0 until drivers } ?: 0

    /**
     * The driver Auto ran before an update ([prev], the `device` pref "driver") is carried over only when the trial or
     * the speed check moved there, not when it was just Auto's first pick then, so a new best first reaches devices
     * already playing. [prevFirst] is the `device` pref "driver_first" (the chain's first at that start); installs from
     * before it compare with the first picks Auto had until 2026-11-15.
     */
    fun carryOver(prev: Driver?, prevFirst: String?, f: Family): Driver? {
        prev ?: return null
        val first = Driver.byId(prevFirst) ?: when {
            f.vendor == Vendor.ADRENO && (f.model == 0 || f.model in 700..799 && f.model !in setOf(710, 722)) -> Driver.TURNIP
            f.vendor == Vendor.MALI && f.model == 615 -> Driver.SYSTEM
            else -> autoDriver(f).value
        }
        return prev.takeIf { it != first }
    }

    /** The driver Auto last ran here ([id], the `device` pref "driver"); null for a removed driver. */
    fun autoRan(id: String?): Driver? = Driver.byId(id)

    /**
     * What runs in place of Settings' pick [pickId] once it has failed here: the driver Auto last ran ([ranId]), else
     * Auto's for the GPU ([auto]), else the next in its [chain]; never the pick itself while there is another.
     */
    fun insteadOf(pickId: String?, ranId: String?, auto: Driver, chain: List<Driver>): Driver =
        (listOfNotNull(autoRan(ranId), auto) + chain).firstOrNull { it.id != pickId } ?: auto

    /** Auto's driver for the system GPU's family; [upscale] is the parallel-RDP Resolution the game starts at. */
    fun autoDriver(f: Family, upscale: Int = 1): Pick<Driver> = when {
        // faux123's Turnip (Duo fixes) draws Mario Party 2's text boxes without the stray lines the general build
        // leaves, and passed the 82-game compat run (2026-11-04)
        // Best first (2026-11-15):
        // ARMSX2's Turnip on the 722 and the 740 (smoke bench 102% / 105% of faux123 / Gen8, Odin 2 Portal A/B up to
        // +15% uncapped; compat duo-armsx2 and o2p-armsx2 82/82; Mario Party 2's text boxes drawn as faux123 draws them),
        // malisx2 on the Mali-G615 (0.6.1 since 2026-11-30, : 1.07x the stock driver over 14 games
        // uncapped, where the 0.5.0 bundled before had fallen to 0.81x, mxg615a-477m; 0.5.0 measured 113% when picked).
        // 0.8.1 from source since 2026-12-26, with subgroup arithmetic not offered: level with 0.6.1 at 1x over 4 games, +1 to
        // +4% at 2x, same pictures; as released it was 11 to 30% slower above 1x, where the core then picked its subgroup shaders.
        // Build 2 since 2026-12-27: level on the G615; without a limit against build 1, same pictures, the G57 at 2x +34 and +39%
        // and the G52 at 1x +24 to +48% on three devices. The phone's own driver is still 1.10 to 1.24x faster on the G52,
        // so it stays first there.
        // 4x on the Adreno 722 too since Turnip 010 (2026-12-24): +12.4% over 22 games uncapped against Qualcomm's driver,
        // which was the faster there against 009 (2026-12-09).
        f.vendor == Vendor.ADRENO && f.model == 722 -> Pick(Driver.JOEY64, "Adreno 722: Joey64 Turnip (fastest measured)")
        f.vendor == Vendor.ADRENO && f.model == 740 -> Pick(Driver.JOEY64, "Adreno 740: Joey64 Turnip (fastest measured)")
        f.vendor == Vendor.ADRENO && f.model == 735 -> Pick(Driver.JOEY64, "Adreno 735: Joey64 Turnip 015")
        f.vendor == Vendor.ADRENO && f.model == 750 -> Pick(Driver.JOEY64, "Adreno 750: Joey64 Turnip 015")
        // The 710 since Turnip 010 (2026-12-24): +9.9% over 7 games at 2x uncapped against Turnip Gen8 V38, same pictures.
        f.vendor == Vendor.ADRENO && f.model == 710 -> Pick(Driver.JOEY64, "Adreno 710: Joey64 Turnip (fastest measured)")
        // Above 1x the phone's own driver (RG477M, 2026-12-25, uncapped against malisx2 0.6.1, same pictures): 2x +2 to +14% over 4 games,
        // 3x +27 to +35%, 4x +27 to +43%. 1x stays with malisx2, 4 to 75% faster there.
        f.vendor == Vendor.MALI && f.model == 615 && upscale > 1 -> Pick(Driver.SYSTEM, "Mali-G615 above 1x: system driver (fastest measured)")
        f.vendor == Vendor.MALI && f.model == 615 -> Pick(Driver.MALISX2, "Mali-G615: malisx2 (fastest measured)")
        // The G57 (RG 476H, 2026-12-31 and 2027-01-01), uncapped, malisx2 0.8.1 build 3 against the phone's own driver, same
        // pictures: 1x median +33% over 23 games, faster in all; 2x +10%, faster in 18, slower in 3; 3x +2% over 7. At 4x it is
        // behind (-3% over 23, slower in 9, faster in 4), so the phone's own driver from there on. 3.5x counts as 4x (ResStep.whole).
        // Measured on one chip only (four cores, Arm r40p0). The G57 isn't in [tested], so its first picture is judged on every
        // install: a black one, or a start that ends before it, moves on to the phone's driver (checked on the RG 476H, both forced). Known from a two-core G57 on
        // Arm r38p1 (app 0.3.0): the phone's driver ended and malisx2 build 2 stayed black, so the cause may not be the driver.
        // malisx2 uses the core count only to size thread memory and to split compute work, and the kernel interface only to
        // pick a job layout, which it checks at the start. The picture test reads the core's own picture, not the window: a
        // window that stays black with a good picture behind it isn't noticed (malisx2 asks for uncompressed window buffers).
        f.vendor == Vendor.MALI && f.model == 57 && upscale > 3 -> Pick(Driver.SYSTEM, "Mali-G57 from 4x: system driver (fastest measured)")
        f.vendor == Vendor.MALI && f.model == 57 -> Pick(Driver.MALISX2, "Mali-G57: malisx2 (fastest measured)")
        // The RG DS (RK3568, Arm g25p0, 2026-12-31), 23 games at 1x uncapped, malisx2 0.8.1 against its own driver:
        // median +28% at stock clocks, faster in all; +33% in powersave, faster in 22 (Yoshi's Story 26.5 to 23.8); same pictures.
        // Other G52s keep their own driver: it is ahead on the RG353P (median 4%) and the Flip.
        f.vendor == Vendor.MALI && f.model == 52 && f.rk3568 && upscale == 1 -> Pick(Driver.MALISX2, "Mali-G52 on the RK3568: malisx2 (fastest measured)")
        // 8x on Adreno 8xx (Odin 3, Adreno 830; 2026-11-09): Turnip draws nothing with a 256 or
        // 512 MB upscaled RDRAM buffer although it reports 2047 MB (odin3-t8-*); Qualcomm's driver draws 8x (up8-odin3-sysdrv,
        // odin3-8xsysprdp-compat). Only a8xx: a6xx/a7xx report 128 MB, so 8x is capped to 4x there on any driver.
        // 4x too (2026-11-09): on the Odin 3 the stock driver ran the quick set +16% uncapped at 4x
        // (odin3-drv) and, capped at 60 fps, with 4-9 ms less input lag in every game and no frames over 33 ms
        // (odin3-drv4xcap60b). 1x and 2x too (2026-11-10, after ): capped at
        // 1x the two drivers are even (odin3-drv1xcap60: input lag 21.6 vs 22.0 ms, no frame over 33 ms on either), and the
        // stock driver passed compat at 1x (odin3-sys1x-compat, 82/82, 0 black) and on the 2x set (odin3-sys2x-set).
        f.vendor == Vendor.ADRENO && f.model in 800..899 -> Pick(Driver.SYSTEM, "Adreno 8xx: system driver")
        // Adreno 6xx: TurnipZ, the fastest on the 650 and 613 (see chain); T19 was first only while it was the one
        // driver with the 8-bit storage parallel-RDP needed there, before the core's fallback (2026-11-21)
        f.vendor == Vendor.ADRENO && f.model == 613 -> Pick(Driver.JOEY64, "Adreno 613: our Turnip (no GPU lost in 10-minute plays, 1.25x the system driver)")
        f.vendor == Vendor.ADRENO && f.model in 600..649 -> Pick(Driver.JOEY64, "Adreno 610-640: our Turnip (as on the 613; the system driver ran slow in reports)")
        // The 650-690: ARMSX2 (TurnipZ's specks at 1x, see chain)
        f.vendor == Vendor.ADRENO && f.model in 650..699 -> Pick(Driver.JOEY64, "Adreno 650+: Joey64 Turnip (TurnipZ draws specks at 1x)")
        // An unsupported kernel chip ID returns VK_ERROR_INCOMPATIBLE_DRIVER. The trial then tries Gen8 and System.
        f.vendor == Vendor.ADRENO && f.model in 700..799 -> Pick(Driver.JOEY64, "Adreno 7xx: Joey64 Turnip 015")
        f.vendor == Vendor.ADRENO && f.model == 0 -> Pick(Driver.JOEY64, "Adreno, model not known: Joey64 Turnip 015")
        f.vendor == Vendor.ADRENO -> Pick(Driver.SYSTEM, "Adreno outside 6xx-8xx: system driver")
        // The phone's own driver on the other Malis: on the G52 1.10 to 1.24x malisx2 build 2 (2026-12-27).
        f.vendor == Vendor.MALI -> Pick(Driver.SYSTEM, "Mali: system driver")
        else -> Pick(Driver.SYSTEM, "other GPU: system driver")
    }

    /**
     * Auto's renderer: parallel-RDP needs Vulkan 1.1 (canParallel: the driver was asked for its features; without 16-bit
     * or 8-bit storage buffers the core uses its 32-bit fallback since 2026-11-21: Adreno 610-640 have no 16-bit, the
     * Adreno 650 no 8-bit on most drivers), and a driver known to run it: a custom one, or stock Mali. Else GLideN64.
     */
    fun autoRenderer(vulkan11: Boolean, canParallel: Boolean, customDriver: Boolean, f: Family,
                     littleCoresOnly: Boolean = false, upscale: Int = 1, tryStock: Boolean = false): Pick<String> = when {
        !vulkan11 -> Pick("gliden64", "no Vulkan 1.1: GLideN64")
        !canParallel -> Pick("gliden64", "no Vulkan 1.1 features: GLideN64")
        customDriver -> Pick("parallel", "custom driver: parallel-RDP")
        // The stock driver on Adreno 8xx runs parallel-RDP (Odin 3 / Odin 3 Portal, Adreno 830: 82/82 compat at 4x and 8x), so
        // Auto never gives it GLideN64, at any resolution (2026-11-09).
        f.vendor == Vendor.ADRENO && f.model in 800..899 -> Pick("parallel", "stock Adreno 8xx: parallel-RDP")
        // The stock driver, picked by hand or by the trial for 4x on the Adreno 722, runs parallel-RDP (Duo, 2026-12-09).
        f.vendor == Vendor.ADRENO && f.model == 722 && upscale >= 4 -> Pick("parallel", "stock Adreno 722 at 4x: parallel-RDP")
        // Little-core Malis (RK3566: 4x Cortex-A55, 1-core Mali-G52) had GLideN64 from 2026-11-09 to 11-22, when
        // parallel-RDP held full speed in no game there. With the RSP JIT and single-threaded commands it measured level
        // (RG353P capped 1x, 10 games, geomean 0.996: better in OoT, Paper Mario and Conker and none of GLideN64's 0.7-1 s
        // hitches, a little slower in GoldenEye, Perfect Dark and SM64), so they get
        // parallel-RDP too (2026-11-22). littleCoresOnly stays in the signature and the log.
        f.vendor == Vendor.MALI && littleCoresOnly -> Pick("parallel", "stock Mali, only little CPU cores (A53/A55): parallel-RDP")
        f.vendor == Vendor.MALI -> Pick("parallel", "stock Mali: parallel-RDP")
        // The trial's system-driver step (2026-11-15): parallel-RDP is tried on any stock driver with the features;
        // the trial steps down to GLideN64 when it shows no picture
        tryStock -> Pick("parallel", "trial: parallel-RDP on the stock driver")
        else -> Pick("gliden64", "stock driver not known to run parallel-RDP: GLideN64")
    }

    /**
     * Games Auto starts on GLideN64 (which brings the HLE RSP) where the GPU rule above gave parallel-RDP, by ROM MD5
     * (the library's md5, RetroAchievements' N64 hash). Settings › Video › Renderer and --es renderer still win.
     */
    private val GLIDEN_GAMES = mapOf<String, String>(
        // Onegai Monsters left this list 2026-12-09: its block junk was parallel-RDP's tile binning (a start X left of
        // x = 0 read as an overflow, so edges were binned over the whole width and a pass ran past the tile-instance
        // buffers); the core sign-extends it, so parallel-RDP draws its rooms clean.
        // SM64 Last Impact left this list 2026-12-08: its file-select cut on every LLE RSP was the hack's negative
        // camera far plane (perspNorm 0xFFFF, which only the real microcode reads); the core sets it positive in
        // memory (fix_negative_far, N64_FAR_FIX), so parallel-RDP draws it whole.
    )

    /**
     * Chain levels the speed check never tries on [f] (2026-11-30): malisx2 on a Mali with a
     * model number under 600 (G52/G57 class), where it isn't faster than stock (the G52's 1.10 to 1.24x, 2026-12-27) and a try froze 5 s once
     * per game. It stays in [chain] as the trial's fallback when the system driver fails. Not where it is Auto's first.
     */
    fun speedSkip(f: Family, chain: List<Driver>): Set<Int> =
        if (f.vendor == Vendor.MALI && f.model in 1 until 600) chain.indices.filter { it > 0 && chain[it] == Driver.MALISX2 }.toSet() else emptySet()

    /**
     * GPUs we run ourselves (2026-11-15 night: where we have the device to test on, we choose its best
     * driver, and it stays unless a game is broken): Auto's pick there is our measured best, so the speed
     * check and the reports' list leave them alone; a broken game gets a [gameDriver] rule. Thor and Odin 2
     * Portal (Adreno 740), RG DDS (735), Pocket FIT (750), Duo (722), Odin 3 and Odin 3 Portal (830), Retroid Pocket 5 (650), RG 55G1 (613;
     * both since 2026-11-30), RG477M (Mali-G615), Flip and Pocket Block (Mali-G52). The trial still steps
     * down from a driver that doesn't load. A new test device's GPU joins once measured. Not the A32 (AYANEO
     * Pocket S, Snapdragon G3x Gen 2): a 740 by its family, but none of ours ([UNTESTED_MARKETING]).
     */
    fun tested(f: Family): Boolean = when (f.vendor) {
        Vendor.ADRENO -> f.model in setOf(735, 740, 750, 722, 830, 650, 613) && marketingName(f) !in UNTESTED_MARKETING
        Vendor.MALI -> f.model in setOf(615, 52) && TESTED_MALI_CORES[f.model].let { it == null || (maliCores(f) ?: it) == it }
        Vendor.OTHER -> false
    }

    /**
     * Shader cores of the Mali we measured, where its name gives them: the RG477M's "Mali-G615 MC6". A G615 with fewer
     * (moto g86 5G's "Mali-G615 MC2", reports 1704-1705: Glover 19-21 drawn fps on malisx2) isn't the GPU we tested,
     * so its trial and speed check run. A name without a count is taken as ours. The G52 isn't listed: ours report
     * "Mali-G52" and "Mali-G52 MC2".
     */
    private val TESTED_MALI_CORES = mapOf(615 to 6)

    /** The core count in a Mali name ("MC6", "MP2"), or null when it has none. */
    fun maliCores(f: Family): Int? = Regex("""\bM[CP](\d+)\b""").find(f.name)?.groupValues?.get(1)?.toInt()

    /**
     * Per-game drivers on a tested GPU (2026-11-15 night: a game broken on the GPU's chosen driver gets the driver
     * that draws it right, the rest keep the best): ROM MD5 to (GPU family key, driver, why). The key is
     * "adreno740", "mali615" and so on; each line goes in with its fix, its evidence and its gamedb entry.
     * Empty since 2026-12-27: Pokemon Snap ran the system driver on the Mali-G615 from 2026-11-30, when malisx2 0.6.1
     * was slow in it; malisx2 0.8.1 build 2 holds full speed there (its numbers are in gamedb/games.json).
     */
    private val GAME_DRIVERS: Map<String, List<Triple<String, Driver, String>>> = emptyMap()

    fun familyKey(f: Family): String = f.vendor.name.lowercase() + f.model

    /** Auto's driver for this game on this GPU when a rule gives it one, else null. */
    fun gameDriver(md5: String?, f: Family, rules: Map<String, List<Triple<String, Driver, String>>> = GAME_DRIVERS): Pick<Driver>? =
        md5?.lowercase()?.let { rules[it] }?.firstOrNull { it.first == familyKey(f) }?.let { Pick(it.second, it.third) }

    /** [gameDriver] by family key ("mali615"), for callers that know only the key (the launch handoff). */
    fun gameDriverByKey(md5: String?, key: String?, rules: Map<String, List<Triple<String, Driver, String>>> = GAME_DRIVERS): Driver? =
        if (key == null) null else md5?.lowercase()?.let { rules[it] }?.firstOrNull { it.first == key }?.second

    /** The [md5s] that have a per-game driver rule on any GPU, sorted (the second-driver warm-up's games). */
    fun ruleGames(md5s: Collection<String>, rules: Map<String, List<Triple<String, Driver, String>>> = GAME_DRIVERS): List<String> =
        md5s.map { it.lowercase() }.filter { it in rules }.distinct().sorted()

    /** Auto's per-game renderer, or null when the game has none. */
    fun gameRenderer(md5: String?): Pick<String>? = md5?.lowercase()?.let { GLIDEN_GAMES[it] }?.let { Pick("gliden64", it) }

    /**
     * The driver trial's picture test (2026-11-15): [frame] as NativeBridge.captureFrame gives it (width and height as
     * little-endian u32, then RGBA rows) has a picture, not just black or noise. The frame is cut into 32 x 24 cells, each
     * the average of 8 x 8 points in it; lit when at least 2 cells average a channel over 24, so a small logo on black
     * counts but scattered dots don't (Turnip R2 on the Odin 3 Portal's 830 draws faint noise all over, which single
     * points took for a picture).
     */
    fun lit(frame: ByteArray?): Boolean {
        if (frame == null || frame.size < 8) return false
        fun u32(o: Int) = (frame[o].toInt() and 0xff) or ((frame[o + 1].toInt() and 0xff) shl 8) or
            ((frame[o + 2].toInt() and 0xff) shl 16) or ((frame[o + 3].toInt() and 0xff) shl 24)
        val w = u32(0); val h = u32(4)
        if (w <= 0 || h <= 0 || frame.size < 8 + w.toLong() * h * 4) return false
        val cw = 32; val ch = 24
        var litCells = 0
        for (cy in 0 until ch) for (cx in 0 until cw) {
            val x0 = cx * w / cw; val x1 = maxOf(x0 + 1, (cx + 1) * w / cw)
            val y0 = cy * h / ch; val y1 = maxOf(y0 + 1, (cy + 1) * h / ch)
            var r = 0; var g = 0; var b = 0; var n = 0
            for (sy in 0 until 8) for (sx in 0 until 8) {
                val x = minOf(w - 1, x0 + (x1 - x0) * (2 * sx + 1) / 16)
                val y = minOf(h - 1, y0 + (y1 - y0) * (2 * sy + 1) / 16)
                val o = 8 + (y * w + x) * 4
                r += frame[o].toInt() and 0xff; g += frame[o + 1].toInt() and 0xff; b += frame[o + 2].toInt() and 0xff; n++
            }
            if (maxOf(r, g, b) > 24 * n) litCells++
        }
        return litCells >= 2
    }

    /** Arm's little cores by /proc/cpuinfo "CPU part": Cortex-A32, A35, A53, A55, A510, A520 (the core's list, 2026-12-12). */
    private val LITTLE_PARTS = setOf(0xd01, 0xd04, 0xd03, 0xd05, 0xd46, 0xd80)

    /** True when /proc/cpuinfo lists cores and every one is a little core (an RK3566's four A55s); false when unreadable. */
    /** Every core the same part (RK3566: 4x A55): no core faster than the rest, so no prime for N64_PRIME_RULE to find. */
    fun equalCores(cpuinfo: String?): Boolean {
        val parts = Regex("""CPU part\s*:\s*0x([0-9a-fA-F]+)""").findAll(cpuinfo.orEmpty()).map { it.groupValues[1].lowercase() }.toList()
        return parts.size >= 2 && parts.toSet().size == 1
    }

    fun littleCoresOnly(cpuinfo: String?): Boolean {
        val parts = Regex("""CPU part\s*:\s*0x([0-9a-fA-F]+)""").findAll(cpuinfo.orEmpty()).map { it.groupValues[1].toInt(16) }.toList()
        return parts.isNotEmpty() && parts.all { it in LITTLE_PARTS }
    }

    /** An environment variable (core or host switch) or a core option this GPU gets by default; --es env/opts still win. */
    data class Setting(val key: String, val value: String, val coreOption: Boolean, val rule: String)

    /** The environment settings of [list] to set: a key already set ([isSet]: a dev --es env, or a test) wins over the table. */
    fun envToSet(list: List<Setting>, isSet: (String) -> Boolean): List<Setting> = list.filter { !it.coreOption && !isSet(it.key) }

    /** Before the driver loads (the KGSL hook reads it then); by device. */
    fun beforeDriver(deviceModel: String): List<Setting> = buildList {
        // KGSL GPU priority 1 for the bundled Turnip's contexts on the Odin 3 only (2026-11-07): +3.6% uncapped
        // there (odin3-gpu2, 13 of 14 games up); flat on the Portal (portal-gpu2). --es env N64_KGSL_PRIO= turns it off.
        if (deviceModel == "Odin3") add(Setting("N64_KGSL_PRIO", "1", false, "Odin 3: KGSL priority 1"))
    }

    /** After the driver is chosen, by the family of the GPU in use (the custom driver's, else the system's). */
    /**
     * Present lead (N64_PACE_BASE_US, microseconds) by chip (ro.board.platform) for devices whose compositor shows a 30 fps
     * game's frames a refresh late with the usual lead. Each display asks frames ahead by its own presentation deadline
     * (dumpsys display presentationDeadlineNanos: Flip and RG353P 16.7 ms, Pocket Block 28.6 ms), but the lead that
     * works isn't one formula from it (deadline + 1.3 ms on the Flip, + 9 on the Pocket Block), so each is measured.
     * Only on a 60 Hz class screen, under [PACE_LEAD_MAX_HZ] ([settings]' refreshHz): each lead was measured on a 60 Hz handheld, and a chip
     * name covers phones and tablets with faster screens too (kona: every Snapdragon 865/870).
     */
    val PACE_LEAD_US = mapOf("ums512" to 18000, "rk356x" to 18000, "kona" to 17000)
    /**
     * Chips (ro.board.platform) whose compositor shows fast pacing's frames a refresh late on a 100 Hz or faster screen:
     * fast pacing is off there ([settings]). mt6897 (Dimensity 8300, RG477M at 120.5 Hz), 2026-12-14: 60 fps games went
     * 1-then-3 refreshes about once every 4 s; SurfaceFlinger's own present times (79, 16, 30 s, 5 rounds) had 7-8 uneven
     * gaps by default and 0-3 with N64_PACE_FAST=0, poll->display 17.2-20.6 -> 19.1-22.4 ms (max lower: 22-27 -> 21-25).
     * The desired present time alone (N64_PACE_DESIRED_US, 5-7.5 ms early) changed nothing: the frame reaches the
     * compositor too late for the slot (earliest +12.5 ms).
     */
    val FAST_PACE_OFF = setOf("mt6897")
    /** Bifrost Malis (G31, G51, G52, G71, G72, G76), where the z skip gained or was flat; Valhall and later lost. */
    val BIFROST_MALI = setOf(31, 51, 52, 71, 72, 76)

    /** Below this rate a screen counts as 60 Hz for [PACE_LEAD_US]: panels sold as 60 Hz report up to about 61 Hz
     *  (the RG 55G1 61), and the next class up is 90 Hz. */
    const val PACE_LEAD_MAX_HZ = 65f

    /** GPUs whose 60 Hz timed pacing stays on through one slow window (N64_PACE60_SLOW_WINDOWS=2, [settings]): by family number. */
    val PACE_HOLD_ADRENO = setOf(650)
    val PACE_HOLD_MALI = setOf(52)

    /** [refreshHz]: the screen's fastest rate at its size, as reported (VideoKey.refreshRate from ScreenRefresh). */
    /** Adrenos whose Turnip, and those whose Qualcomm driver, get parallel-RDP's 32-bit storage path at every Resolution. */
    val NO8_TURNIP = setOf(722, 735, 740)
    val NO8_SYSTEM = setOf(722, 735, 740, 830)
    /** Adrenos whose Turnip gets it above 1x only: the TG4070's 710 gained in all 23 short-list games at 2x (+6-57%) and 4x
     *  (+9-72%), but at 1x lost The New Tetris -18%, Yoshi's Story -20% and Ocarina of Time -5% (2026-12-22). */
    val NO8_TURNIP_UP = setOf(710)
    /** The same for a Qualcomm driver that names no model: the G2 Gen 2's 735 calls itself "Adreno (TM) 22" (RG DDS). */
    val NO8_SYSTEM_NAMES = setOf("Adreno (TM) 22")

    /** Environment a custom driver reads once, when it is first opened: set before its probe. Turnip on the Adreno 722
     *  (2026-12-23): its render passes drawn in tiles hang the GPU within seconds of an uncapped start or of fast-forward,
     *  the one-pass Sharp pixels draw and RetroArch shader presets alike, with our Turnip 009 and 010; drawn straight to
     *  memory (TU_DEBUG=sysmem) they never did. parallel-RDP's own work is compute; its picture passes change over too. [f]: the system driver's family. */
    fun driverEnv(f: Family): Map<String, String> =
        if (f.vendor == Vendor.ADRENO && f.model == 722) mapOf("TU_DEBUG" to "sysmem") else emptyMap()
    /** Adrenos whose passes stay at 256 triangles at 4x (the rest take 512). */
    val PRIMS_256_4X = setOf(722, 830)

    /** Adrenos that space the tiles' words for the triangles a pass has, where the lean binning runs (N64_RDP_TIGHT_BIN). */
    val LEAN_TIGHT = setOf(722)
    /** Malis where the core looks for everything a pass paints over at 1x too; on the others, unmeasured ones included, it does
     *  less there to find it (N64_RDP_TILE_COVER_SLOW_AT). */
    val COVER_FULL_MALI = setOf(57)
    /** Where 2D and backgrounds blend on a path of their own above 1x (N64_RDP_SIMPLE_BLEND_AT), by GPU: only Resolutions it
     *  was measured to gain at. */
    val SIMPLE_BLEND_ADRENO = mapOf(722 to listOf(4), 740 to listOf(4), 650 to listOf(2))
    val SIMPLE_BLEND_MALI = mapOf(615 to listOf(4))
    /** Where passes that compare no depth leave the read of the old depth out (N64_RDP_DEPTH_SKIP_AT), by GPU: only
     *  Resolutions it was measured to gain at. */
    val DEPTH_SKIP_ADRENO = mapOf(710 to listOf(2), 722 to listOf(4), 740 to listOf(4), 830 to listOf(8), 650 to listOf(2), 613 to listOf(1, 2))
    val DEPTH_SKIP_MALI = mapOf(615 to listOf(4), 57 to listOf(2), 52 to listOf(2))
    /** Where a graphics program a second draw asks for is built before the others that wait (N64_RDP_REUSE_AT), by GPU: only
     *  Resolutions where first minutes had fewer sound gaps with it. */
    val REUSE_ADRENO = mapOf(650 to listOf(2))
    /** Where a smaller general program draws until a pass's own is built (N64_RDP_SINGLE_FALLBACK_AT), by GPU: only
     *  Resolutions where a first play froze for less time with it. A half step by its factors across and down: "1x2" is 1.5x,
     *  "2x3" 2.5x, "3x4" 3.5x. */
    val SINGLE_ADRENO = mapOf(610 to listOf("1x2", "2x3"), 613 to listOf("1", "2", "1x2", "2x3", "3x4"), 650 to listOf("2", "1x2", "2x3", "3x4"),
        710 to listOf("1x2", "2x3", "3x4"), 722 to listOf("2x3", "3x4"), 740 to listOf("2x3", "3x4"), 750 to listOf("2x3", "3x4"), 830 to listOf("1x2", "3x4"))
    val SINGLE_MALI = mapOf(52 to listOf("1", "2", "1x2", "2x3", "3x4"), 57 to listOf("1x2", "2x3", "3x4"))

    /**
     * Where parallel-RDP's lean tile binning (992 triangles a pass) runs and what a pass surely paints over later is left out
     * (the core's N64_RDP_LEAN_AT and N64_RDP_TILE_COVER_AT): at every Resolution, half steps too, on every GPU. Measured on
     * the Adreno 610, 613, 650, 710, 722, 735, 740 and 830 and the Mali-G52, G57 and G615 (2026-12-27). The core has a
     * program for a GPU without subgroups or small storage, and bins as before when one can't be made; its log says "lean
     * binning 2: on" and "tile cover: on". 992 triangles a pass take 2 / 8 / 30 / 120 MB more than 512 at 1x / 2x / 4x / 8x.
     */
    const val TILES_AT = "all"

    /**
     * [list] with both off, and the present thread: for a start after a driver that stopped or drew nothing
     * ([GpuTrial.Pick.fellInPlay]). All three are on with every driver of a GPU, so they can be what made one fail.
     */
    fun withoutTiles(list: List<Setting>): List<Setting> = list.map {
        if (it.key == "N64_RDP_LEAN_AT" || it.key == "N64_RDP_TILE_COVER_AT" || it.key == "N64_PRESENT_LATER") it.copy(value = "0", rule = "off: an earlier driver stopped or drew nothing here") else it
    }

    /** The core's N64_RDP_SIMPLE_BLEND_AT, or null where it isn't used. */
    fun simpleBlendAt(f: Family): String? = when (f.vendor) {
        Vendor.ADRENO -> SIMPLE_BLEND_ADRENO[f.model]
        Vendor.MALI -> SIMPLE_BLEND_MALI[f.model]
        else -> null
    }?.joinToString("_")

    /** The core's N64_RDP_DEPTH_SKIP_AT, or null where it isn't used. */
    fun depthSkipAt(f: Family): String? = when (f.vendor) {
        Vendor.ADRENO -> DEPTH_SKIP_ADRENO[f.model]
        Vendor.MALI -> DEPTH_SKIP_MALI[f.model]
        else -> null
    }?.joinToString("_")

    /** The core's N64_RDP_REUSE_AT, or null where it isn't used. */
    fun reuseAt(f: Family): String? =
        if (f.vendor == Vendor.ADRENO) REUSE_ADRENO[f.model]?.joinToString("_") else null

    /** The core's N64_RDP_SINGLE_FALLBACK_AT, or null where it isn't used. */
    fun singleAt(f: Family): String? = when (f.vendor) {
        Vendor.ADRENO -> SINGLE_ADRENO[f.model]
        Vendor.MALI -> SINGLE_MALI[f.model]
        else -> null
    }?.joinToString("_")

    fun settings(f: Family, littleCoresOnly: Boolean = false, platform: String? = null, refreshHz: Float = 60f, upscale: Int = 1, equalCores: Boolean = false,
                 malisx2: Boolean = false): List<Setting> = buildList {
        val mali = f.vendor == Vendor.MALI
        val adreno = f.vendor == Vendor.ADRENO
        // Preparing graphics (prepgfx mockup 2026-12-07): the first frame waits for the
        // game's whole pre-build list, with the window and Skip while a real compile runs (the first start after a
        // shader-changing update), so that start plays at full speed. Only on CPUs with only little cores ():
        // Conker after a cache wipe, the RG353P (4x A55) ran 4-45 fps for ~50 s with 7.5 s of stalls without
        // it (0.2.13 core) and 57-59.7 after a 45 s wait with it; the T820 and D8300, with big cores, stayed at 180+ and
        // 337+ fps uncapped from the first 5 s without it, so there it only delayed the start (4.5-7.9 s). Not Adreno,
        // which pre-builds nothing (below).
        if (!adreno && littleCoresOnly) add(Setting("N64_RDP_PREPARE", "1", false, "Preparing graphics before the first frame (only little CPU cores)"))
        // Early acquire on Mali (2026-11-05): after 30 new frames in a row the next frame acquires its swapchain
        // image early. Flip compat 82/82 (flip-early30); no gain on the 120 Hz Adrenos, where GoldenEye judders with it.
        if (mali) add(Setting("N64_EARLY_ACQUIRE", "30", false, "Mali: early acquire"))
        // An 18 ms present lead on the Unisoc T610/T618 (ums512) and the RK3566 (rk356x), 2026-12-09 (the T610/T618 plan,
        // the 2S player's Banjo stutters): with the usual lead about one 30 fps frame a second is shown a refresh late
        // (50 ms then 17 ms). Capped 1x, stutters per 120-150 s, default vs 18 ms, two rounds each: Flip Banjo 122-130 ->
        // 16-18 (16 ms 43-47, 20 ms 13-14 at +2 ms lag), Conker 70-81 -> 2, Mario Tennis 109-110 -> 10-11, GoldenEye 84-92 ->
        // 46-51, OoT 185-193 -> 142-148, poll->display the same or lower; RG353P Banjo 114-122 -> 37-43, OoT 154-160 -> 141-144,
        // the rest level (they run under full speed there). Not the Pocket Block (MT6768, the same GPU, a 28.6 ms deadline):
        // 38 ms fixes its 30 fps games (Banjo 223-234 -> 15-18, Conker 254-265 -> 1-2, GoldenEye 42-43 -> 7-8, lag level)
        // but hurts the others (Mario Tennis, 60 fps, 17-22 -> 186-204; OoT, 20 fps, 2-12 -> 73): it needs a lead by the
        // game's own frame rate, not one number.
        // A 17 ms lead on the Snapdragon 865 (kona: Retroid Pocket 5, 60 Hz, Adreno 650), 2026-12-09: its SurfaceFlinger
        // GPU-composes the game (the panel is portrait, the layer ROT_90) and wakes 13.7 ms before the refresh, so fast
        // pacing's 13.5 ms lead only held while the extra lead from missed slots lasted; at 0.98 a frame it fell back under
        // the latch about once a second (Banjo 55-61 frames 50 ms apart in 85 s, the same count in SurfaceFlinger's own
        // present times as in the monitor). Capped 1x, 85 s, default vs 17 ms, two rounds: Banjo 55, 60, 61, 60 -> 4, 3, 5, 7,
        // DK64 75 -> 3; poll->display 17.9-18.4 -> 18.3-19.4 ms. presentationDeadlineNanos is 16.7 ms there as on the Flip.
        // N64_PACE_BASE_US also keeps fast pacing off, as measured.
        // 60 Hz class screens only (2026-12-09; under 65 Hz, so a 60.5 or 61 Hz report still counts): at 120 Hz the 17 ms lead added 3.3-6.2 ms poll->display and never helped
        // (Odin 2 Portal, Odin 3 Portal; the RG477M the same), so a faster screen keeps fast pacing as by default.
        val lead = if (platform != null && refreshHz < PACE_LEAD_MAX_HZ) PACE_LEAD_US[platform.lowercase()] else null
        if (lead != null) add(Setting("N64_PACE_BASE_US", lead.toString(), false, "$platform: ${lead / 1000} ms present lead"))
        if (platform != null && refreshHz >= PACE_LEAD_MAX_HZ && platform.lowercase() in FAST_PACE_OFF)
            add(Setting("N64_PACE_FAST", "0", false, "$platform: fast pacing off on this screen"))
        // RG477M with a 60 fps code at 120 Hz. The second present alone held the game thread for most of 9 ms.
        if (mali && f.model == 615 && platform?.lowercase() == "mt6897" && refreshHz >= 115)
            add(Setting("N64_P2_THREAD", "1", false, "Mali-G615: present the second interpolated picture on the present thread"))
        // GPU spin 60 on the MediaTek MT6768 (KONKR Pocket Block, Mali-G52 MC2), 2026-12-10: a small compute dispatch after
        // each scanout keeps the GPU's governor from dropping the clock between frames (Snap ~512 -> 662 MHz). Capped 1x,
        // unplugged, brightness 1, 3 rotated rounds: Snap 52.4 -> 58.9 fps, frames over 33 ms 695 -> 92, 1.77 -> 1.92 W
        // (7.6 -> 7.0 h from 100%); Cruis'n 59.0 -> 60.2, 163 -> 24, 1.83 -> 1.88 W; the big cores' limit didn't fall;
        // poll->display +1.5-2.3 ms. Measured on that chip only.
        // 22 with malisx2 ([malisx2]: the driver this start runs): one round takes about three times as long there. With the
        // 60 fps limit, 1x (2026-12-27): 53.6 fps at 60, 60.0 at 22; the phone's driver 60.0 at 60.
        if (mali && platform?.lowercase() == "mt6768") (if (malisx2) "22" else "60").let { add(Setting("N64_RDP_GPU_SPIN", it, false, "mt6768: GPU spin $it")) }
        // Adaptive present lead on every GPU (N64_PACE_ADAPTIVE=1, 2026-12-10, reviews/adaptive-lead-results-2026-12-10.md):
        // the compositor's deadline as the floor plus the extra lead from missed slots, held and decaying back toward it. At
        // full speed it cut stutters 2-14x on the Flip, Pocket Block, RG353P and Adreno 610 for 0-8 ms more poll->display.
        // The native side applies it only under 65 Hz (pacelead::adaptiveApplies) and ignores the table lead above there.
        // =2 since 2026-12-15 (=1 adds the cadence-slot test, pace_lead.h CadenceSlip: a game showing a picture every N
        // refreshes that slips to N+1 then N-1 grows the lead too). Capped 1x, rotated rounds, stutters a minute =1 vs =2:
        // RG 55G1 Mario Tennis 193 vs 4.8, Conker 84 vs 38 (poll->display +9.6 ms), Banjo / SM64 level (+1 ms); Pocket Block
        // Mario Tennis 13.9 vs 10.6, Conker 14.0 vs 7.7 (+1.5 ms); Flip Mario Tennis 3.1 vs 2.0, Conker level; RP5 Mario
        // Tennis 3.5 vs 2.8. Never more stutters than =1.
        add(Setting("N64_PACE_ADAPTIVE", "2", false, "adaptive present lead with the cadence test"))
        // On the 60 Hz Snapdragon 865 display, a long queue can turn a steady two-refresh
        // cadence into alternating three and one. Keep the extra lead below one refresh.
        if (adreno && f.model == 650 && f.name.contains("Turnip") && platform.equals("kona", true) && refreshHz < PACE_LEAD_MAX_HZ)
            add(Setting("N64_PACE_LEAD_MAX", "0.85", false, "Adreno 650 on Turnip: cap extra present lead"))
        // Timed pacing stays on through one slow 2 s window that was near full speed without its long frames (a load or a scene
        // change; the second in a row still turns it off, vk_context.cpp). 60 Hz class screens only: it acts nowhere else. Capped
        // 60 s plays, stutters off -> on: Retroid Pocket 5 2x Tony Hawk 2 238 -> 137 (10 plays); Tony Hawk 2, Jet Force Gemini
        // and Conker, 12 plays: Pocket Block 173 -> 103, Flip 148 -> 99; sound dropouts no higher, poll->display +1.2 ms at most
        // (2026-12-23). The Adreno 613 (428 -> 420) and 710 (546 -> 539) were level and other GPUs were not measured, so off there.
        if (refreshHz < PACE_LEAD_MAX_HZ && ((adreno && f.model in PACE_HOLD_ADRENO) || (mali && f.model in PACE_HOLD_MALI)))
            add(Setting("N64_PACE60_SLOW_WINDOWS", "2", false, "timed pacing stays on through one slow window"))
        // Single-threaded RDP command processing on Mali (README item 36): Flip +3.7% uncapped, compat 82/82
        // (flip-st). Adreno keeps the ring (Duo mixed: Banjo -6.4%, Paper Mario -5.7%).
        if (mali) add(Setting("PARALLEL_RDP_SINGLE_THREADED_COMMAND", "1", false, "Mali: single-threaded RDP commands"))
        // With the RSP JIT (below) single-threaded commands win on the Adreno 650 and up too (2026-11-22, bjst, uncapped
        // 1x, ring vs JIT + single-threaded): Retroid Pocket 5 OoT 200.0 -> 319.6, DK64 239.4 -> 359.6, Conker 188.3 ->
        // 254.6, Banjo 543.7 -> 597.3 (the JIT alone lost Banjo there: the ring's worker woke for every small batch);
        // Odin 2 Portal DK64 +24%, Conker +23%, OoT +12%; Odin 3 Portal OoT +29%, Conker +37%; none slower than the ring
        // alone; moving Smash RP5 164.9 -> 186.9. RG 55G1 (613) mixed (OoT -2%, Conker -3%), so it keeps the ring. Short
        // compat 21/21 with both on the RP5, Odin 2 Portal, Odin 3 Portal, RG353P and Flip.
        if (adreno && f.model >= 650) add(Setting("PARALLEL_RDP_SINGLE_THREADED_COMMAND", "1", false, "Adreno 650+: single-threaded RDP commands"))
        // The Adreno 610 and 613 on a Turnip (Auto's pick there, our Turnip) too (2026-12-08).
        // strel6-610/613 on the 0.2.14 candidate with our Turnip, uncapped 1x, 3 rounds, the core's "Will use single threaded
        // command processing." in every single-threaded run: 613 OoT +4.5% (frames over 33 ms 63-85 -> 0-1), GoldenEye +0.7%,
        // Perfect Dark +1%, Conker and Mario Tennis the same; 610 OoT +3.8%, the rest within 1%; none slower. The 11-22 mixed
        // result on the 613 (above) was before our Turnip, so the Qualcomm driver keeps the ring.
        // Extend only the Turnip path to 618-644. This range has no lab device.
        if (adreno && (f.model == 610 || f.model == 613 || f.model in 618..644) && f.name.contains("Turnip"))
            add(Setting("PARALLEL_RDP_SINGLE_THREADED_COMMAND", "1", false, "Adreno 610/613 or 618-644 on Turnip: single-threaded RDP commands"))
        // One frame in flight on the Adreno 613 on Turnip (host N64_FRAMES_IN_FLIGHT=1, 2026-12-15): the frame waits before
        // pacing and the input poll until the last one is done on the GPU, so the CPU no longer runs ahead of a GPU-bound
        // 613 and queues pictures. RG 55G1, capped New Tetris 1x, rotated rounds without the USB dialog: 44.9 -> 40.3 fps
        // (-10%), stutters 882 -> 0.7 a minute, poll->display 53 -> 33 ms. Measured on the 613 only.
        if (adreno && f.model == 613 && f.name.contains("Turnip"))
            add(Setting("N64_FRAMES_IN_FLIGHT", "1", false, "Adreno 613 on Turnip: one frame in flight"))
        // The RSP JIT (core, beebono's aarch64 parallel-RSP JIT, N64_RSP_BJIT=1; 2026-11-22) on every GPU: uncapped 1x
        // RG477M Banjo +19%, Conker +18%, DK64 +11%, SM64 +11% (Smash -3%); Flip Conker +17%, Banjo +6%; RG353P Banjo
        // +25%, capped SM64 52.8 -> 54.9 fps with 72 -> 0 frames over 33 ms; RG 55G1 never slower.
        add(Setting("N64_RSP_BJIT", "1", false, "RSP JIT"))
        // arMLEt, the native RSP graphics path with its RDP lists streamed as each task runs (core armoot-1210, 2026-12-11,
        // reviews/armlet-oot-slowdown-2026-12-10.md), on every GPU; tasks it doesn't run natively still go to the JIT. Uncapped
        // 1x against the JIT, 3 rounds: RG477M OoT +10%; RG353P OoT +3.9%, Snap +4.1%, Perfect Dark +31%; Pocket Block OoT
        // +2.4%, Perfect Dark +80%; Duo Banjo +22%, Snap +10%, OoT +3.4%; RP5 and Odin 2 Portal -5..+9% (Conker -5% on the
        // Portal is the CPU governor's clock). Pictures equal to the JIT; capped compat 23/23 on the RP5, Portal and RG477M.
        add(Setting("N64_RSP_NATIVE", "1", false, "arMLEt native RSP graphics"))
        // Depth-blend box (core N64_DBOX=1, 2026-12-11): the depth-blend dispatch covers the pass's primitive box only.
        // Pictures 168/168 the same; Mario Tennis +6.5-7% at 2x on the RP5 and Odin 2 Portal, +1-3% on the 610/613, Malis flat.
        add(Setting("N64_DBOX", "1", false, "depth-blend box"))
        // Triangles a parallel-RDP pass (core N64_RDP_MAX_PRIMS, 256 when unset; 2026-12-11): 512 on every GPU, pictures the
        // same on the short list everywhere (Odin 3 Portal, RP5, RG477M, RG DDS, Odin 2 Portal). Uncapped RG353P +9-10%,
        // RG477M +27-33%, RG 476H +7%; at 60 fps the GPU time a frame drops 3-12% (Duo, RP5, Odin 2 Portal, Pocket Block).
        // 992 on Mali (the core's 64K span setups): RG353P +3-6% over 512 (2x up to +19.5%), RG 476H Tennis +1.7%, Conker
        // +4.9%, Flip 2x +2.6-4.9%, Pocket Block short list 91/92 same and no game below -1%. The G615 stays at 512 until its
        // own short check. The Adreno 722 and 830 at 4x take 256 again (2026-12-15): there the GPU's shading is the limit and a
        // 512 pass gives each tile a longer list; 14 short-list games uncapped, Auto driver: Odin 3 Portal +1.2%, Duo +0.7%.
        val prims = when {
            mali && f.model != 615 -> "992"
            adreno && f.model in PRIMS_256_4X && upscale >= 4 -> "256"
            else -> "512"
        }
        add(Setting("N64_RDP_MAX_PRIMS", prims, false, if (prims == "256") "triangles a pass (Adreno ${f.model} at 4x)" else "triangles a pass"))
        // Lean binning with 992 a pass (N64_RDP_LEAN_AT=<Resolutions>; a pass ends at 256 while the GPU has nothing to do, so a
        // picture doesn't wait for a pass to fill; 2026-12-25). The core decides by the Resolution it draws at, each time it
        // makes its renderer, so a netplay room, a native shader, a cap, the resolution hotkeys and fast-forward's step down all
        // get their own; elsewhere N64_RDP_MAX_PRIMS above counts. Frame time uncapped against
        // the passes before, Tony Hawk 2 / Gauntlet Legends / Star Road, 3 plays an arm: 735 4x -15/-20/-18%, 830 4x -9/-18/-9%, 740
        // 4x -7/-13/-13%, 650 2x -4/-5/-6% (4x Gauntlet -5%, Majora -5%), 610 1x -4/-6/-5%, G615 4x -2/-3/-3%,
        // 613 1x -2/-3/-3%; Duo 4x +3/+5/+3% fps, Last Impact +6% (992 without the lean binning is 2-5% slower in those three
        // there). Under 2% on average or not steady: 710, 735, 830, G52 and G57 at 1x, G52 at 2x.
        // N64_RDP_TIGHT_BIN on the 722 only (2026-12-26): Tony Hawk 2 has passes of 84 triangles there that lost 4% spaced for
        // 992; 77.7 -> 79.7 fps with it at 4x, 0.29 s of shaders in a first play. The others: 1% at most, and pauses of 0.7-1.3 s.
        add(Setting("N64_RDP_LEAN_AT", TILES_AT, false, "lean tile binning, 992 triangles a pass, at every Resolution"))
        if (adreno && f.model in LEAN_TIGHT) add(Setting("N64_RDP_TIGHT_BIN", "1", false, "tile words spaced for the triangles a pass has, there"))
        // The two blends most 2D and backgrounds are drawn with skip the general blender above 1x (N64_RDP_SIMPLE_BLEND_AT,
        // 2026-12-27). Uncapped, same pictures and console memory; Yoshi's Story / Tony Hawk 2 / The New Tetris / a 3D scene of
        // Majora's Mask, 3 plays an arm: 722 4x +9/+5/+4/0%, 740 4x +8/+2/+4/0%, 650 2x +5/+4/+2/0% (4x: +4/+1/+1%, left out),
        // G615 4x +9/+4/+3/-1% (its slowest 5 s 0%).
        simpleBlendAt(f)?.let {
            add(Setting("N64_RDP_SIMPLE_BLEND_AT", it, false, "2D and backgrounds blend on their own path at ${it.replace("_", "x and ")}x"))
        }
        // Passes that compare no depth don't read the old depth (N64_RDP_DEPTH_SKIP_AT, 2026-12-27). Uncapped, slowest 300
        // refreshes, same pictures and console memory; Tony Hawk 2 / World Driver, 3 plays an arm: with the simple blends' path
        // where it is on, 710 2x +1.6/+1.3%, 722 4x +1.8/+1.8% (2 plays), 740 4x +0.7/+1.0%, 650 2x +1.3/+1.8%, G615 4x +0.7/+0.9%, G57 2x
        // +0.8/+0.9%; before that path 613 2x +10/+8.5% and 1x +1.1/+0.9%, 830 8x +2.7/+3.1%, G52 2x +1.0/+1.3% (1x: 0%, left
        // out). 610 1x: within the spread, left out.
        depthSkipAt(f)?.let {
            add(Setting("N64_RDP_DEPTH_SKIP_AT", it, false, "passes without depth tests skip the depth read at ${it.replace("_", "x and ")}x"))
        }
        // What is in use is built first (N64_RDP_REUSE_AT, 2026-12-27): 650 2x, seven first minutes, 42 -> 23 sound gaps. G52 2x: no
        // clear gain, left out; others not measured.
        reuseAt(f)?.let {
            add(Setting("N64_RDP_REUSE_AT", it, false, "graphics programs asked for again are built first at ${it.replace("_", "x and ")}x"))
        }
        // A smaller general program, built after 120 pictures, draws one-cycle passes until their own is there
        // (N64_RDP_SINGLE_FALLBACK_AT, 2026-12-27). Longest frame at a scene change of Tony Hawk 2, first plays, limit on: 650 2x
        // 620 -> 137 ms, 613 2x 518 -> 319 and 1x 227 -> 174, G52 1x 213 -> 132 and 2x 277 -> 215. RK3566
        // (G52 too) 1x 322 -> 205. No freeze there to shorten, left out: 740 4x, 830 8x, G57 2x, G615 4x. Later starts load it
        // in under 5 ms. Half steps (2026-12-31), 1.5x / 2.5x / 3.5x, two first plays an arm: 610 1121 -> 532 / 3181 -> 1535 /
        // 3933 -> 2945, 613 508 -> 402 / 1387 -> 1094 / 2522 -> 1921, 650 252 -> 124 / 1124 -> 229 / 702 -> 348, 710 91 -> 59 / 297 -> 175 /
        // 575 -> 339, 722 none / 129 -> 69 / 258 -> 156, 740 none / 58 -> 39 / 115 -> 80, 750 none / 87 -> 53 / 175 -> 124,
        // 830 86 -> 50 / 101 -> 132 / 139 -> 81, G52 360 -> 251 / 1217 -> 595 / 2323 -> 1106, G57 91 -> 67 / 222 -> 189 /
        // 473 -> 358, G615 none / none / 76 -> 67. The 830 at 2.5x lost with it, the 610
        // at 3.5x fell from 5.4 to 3.7 fps after it, and the G615 has nothing worth it: left out.
        // The rest of each play ran at the same speed.
        singleAt(f)?.let {
            add(Setting("N64_RDP_SINGLE_FALLBACK_AT", it, false, "a smaller general program draws until a pass's own is built at " +
                it.split('_').joinToString(" and ") { n -> when (n) { "1x2" -> "1.5x"; "2x3" -> "2.5x"; "3x4" -> "3.5x"; else -> "${n}x" } }))
        }
        // What a pass surely paints over later is left out of its binning (N64_RDP_TILE_COVER_AT, 2026-12-26). Uncapped, same
        // pictures and console memory; F-Zero X / Super Mario 64 / Mario Kart 64 / Star Road, 3 plays an arm: 722 4x
        // +40/+24/+14/+10%, 735 4x +46/+32/+18/+12% and 2x +31/+30/+16/+14% (with the lean binning's own), 740 4x
        // +42/+36/+20/+11%, 830 4x +22/+8/+8/+13%, 650 2x +24/+12/+7/+3%, 613 1x +16/+12/+4/+2%, 610 1x +15/+9/+4/+3%,
        // G615 4x +36/+9/+9/+7%, G57 2x +28/+17/+9/+4%.
        // On at every Resolution since 2026-12-27, one rule for all. With the lean binning's own, F-Zero X / Super Mario 64 /
        // Star Road / Donkey Kong 64: 710 4x +38/+47/+21/+9% and 1x 0/+11/+5/+9%, 722 2x +18/+25/+9/+4%, 740 2x +20/+38/+19/+5%,
        // 830 8x +40/+54/+27/+14% and 2x +4/+1/+10/0%, 650 4x +19/+18/+5/-5%, 613 2x +17/+23/+6/+1%, 610 2x +23/+34/+12% (three
        // games), G615 8x +29/+36/+14/+5%, G57 4x +33/+27/+14/+4% and 1x +1/+16/-2/+5%. It costs a little where the GPU has
        // little to do: 1x on the 722, 735, 740, 650, 830 and G615 -1 to +5% on average (Star Road down to -7%, Super Mario 64
        // to -6%) and the G615 at 2x +2% (Star Road -5%), all above 240 fps without the limit and at full speed with it.
        add(Setting("N64_RDP_TILE_COVER_AT", TILES_AT, false, "what a pass paints over later is left out, at every Resolution"))
        // Malis at 1x (2026-12-27, uncapped, 3 plays an arm). G52 (RG353P), against none of it: Super Mario 64 +16%, Star Road
        // +2%, Elise level, Conker -1.4% (-4 to -5% and under 60 fps without this). Against the full search: G615 F-Zero X
        // +6%, Star Road +5%, Super Mario 64 and Donkey Kong 64 level; G57 F-Zero X -5%, Super Mario 64 -9%, so not there.
        if (mali && f.model !in COVER_FULL_MALI)
            add(Setting("N64_RDP_TILE_COVER_SLOW_AT", "1", false, "less work to find what is painted over, at 1x"))
        // Thread items 1-3 (2026-12-12, reviews/thread-items-2026-12-11.md). 1: the core's GPU waits poll up to 3 ms (with
        // sched_yield, core spin mode 2) before sleeping, only while frames run short of time (uncapped, fast-forward, 3+
        // long frames a second), so the CPU and GPU governors don't read the waits as idle: uncapped Odin 2 Portal New
        // Tetris +20%, Perfect Dark +9.5%, Yoshi level; RP5 Perfect Dark +64%; Odin 3 Portal New Tetris +27%, Perfect Dark
        // +18%; capped 60 fps everywhere. 2: named threads and a per-thread stats line every 5 s, for the reports' logs; no
        // measurable cost. 3: the emulation thread gets a core of its own only when it is 10% faster than the next (ARMSX2's
        // prime rule): RG477M Perfect Dark capped 46.8 -> 51.5 fps, Odin 3 Portal level.
        add(Setting("N64_SPIN_SHORT", "3000", false, "GPU-wait spin while short of time"))
        add(Setting("N64_THREAD_NAMES", "1", false, "thread names"))
        add(Setting("N64_THREAD_STATS", "1", false, "thread stats line"))
        // Not where every core is the same part (2026-12-15): there the rule finds no prime and leaves the emulation thread
        // sharing its cores, and the old split (a core of its own) was faster: RG353P (RK3566, 4x A55) capped 1x Perfect
        // Dark 35.05 fps without the rule vs 34.65 with it, in every pair; Pocket Block (2+6) flat.
        if (!equalCores) add(Setting("N64_PRIME_RULE", "1", false, "own core only for a prime"))
        // Z skip (core PARALLEL_RDP_ZSKIP=1, 2026-12-11): the rasterizer leaves z out of states with neither Z compare nor Z
        // update. Adreno and Bifrost Malis (G31-G76) only: Duo F-Zero X +18.5%, Yoshi +8.3%; RG 55G1 Yoshi +8.4%; Flip Perfect
        // Dark +11.9%; the rest within 2%. Valhall and later lost (RG 476H G57 Yoshi -5.8%), and an untested Mali family
        // stays off.
        if (adreno || (mali && f.model in BIFROST_MALI)) add(Setting("PARALLEL_RDP_ZSKIP", "1", false, "z skip (Adreno, Bifrost Mali)"))
        // parallel-RDP's no-8-bit-storage path (core PARALLEL_RDP_NO_STORAGE_8BIT=1: RDRAM and TMEM through 32-bit views,
        // 2026-12-15) where its 8-bit reads are the slow kind: Turnip on the Adreno 722 and 740 compiles them to typed image
        // loads (ldib) rather than cached texture loads, so forcing the 32-bit path is faster there (Odin 2 Portal 740,
        // uncapped: 4x +12-36%, 2x +15-31%, 1x 0-10%); the Qualcomm driver on the 722 and 830 gains too (2026-12-15, uncapped,
        // no BENCH: Duo 1x -1 to +8%, 2x +9-18%, 4x +10-19%; Odin 3 Portal 1x flat, 2x 0-7%, 4x +11-22%). Turnip on the 735 (RG DDS, G2 Gen 2) too: Turnip Gen8, Auto's pick there, 1x -0 to +28%, 2x +20-38%, 4x +2-32%; our Turnip 1x flat, 2x 0-11%, 4x 0-41% (its Qualcomm driver, "Adreno (TM) 22", loses at 4x and stays out). Pictures and RDRAM hashes the same as stock in all 23 short-list games on the Duo, Odin 2 Portal and
        // Odin 3 Portal. Never on Mali (G57 -5 to -7%), and other Adrenos stay as they are until measured.
        // The Qualcomm driver on the 735 (RG DDS, "Adreno (TM) 22") and 740 (Odin 2 Portal) for correctness (2026-12-18):
        // its default path fails to build pipeline bd52512111ff4bc7 ("Failed to create compute pipeline", 120-271 per
        // scene) and draws and writes RDRAM wrong; with the 32-bit path, Mario Kart 64 and Mario Party 2 (Europe) states
        // have 0 failures and RDRAM and pictures identical to 0.2.16-rc4 on both. Uncapped it is faster than the broken
        // default at 1x (735 +25-122%, 740 +18-78%) and below it at 4x, where the failed pipelines draw less.
        // [upscale] is the Resolution the game starts at.
        val turnip = f.name.contains("Turnip")
        if (adreno && ((turnip && (f.model in NO8_TURNIP || (upscale > 1 && f.model in NO8_TURNIP_UP))) || (!turnip && (f.model in NO8_SYSTEM || f.name in NO8_SYSTEM_NAMES))))
            add(Setting("PARALLEL_RDP_NO_STORAGE_8BIT", "1", false, if (turnip) "Adreno ${f.model} on Turnip: 32-bit storage path" else "Adreno ${f.model}: 32-bit storage path"))
        // Subgroup shaders off above 1x on the Mali-G57 and G52 (uncapped, same pictures, 2026-12-22 to 12-26): RG 476H 2x +1.4 to
        // +7.5% over 8 games, 4x +4.7 and +6.8% (2 games); Flip 2x +1.4 to +2.9% (3 games). 1x is level on both, so it keeps them,
        // and so does the G615 on its own driver (2x +2.1%, 4x -1.7%).
        if (mali && f.model in setOf(52, 57) && upscale > 1) add(Setting("PARALLEL_RDP_SUBGROUP", "0", false, "Mali-G${f.model} above 1x: no subgroup shaders"))
        // Pictures presented by a thread of their own while a game runs behind on the Mali-G57 (host N64_PRESENT_LATER=3,
        // present_later_rule.h, 2026-12-26): its driver keeps the caller in vkQueuePresentKHR until the GPU is nearly done, so the CPU's and the
        // GPU's half of a frame only follow each other. RG 476H, limit on: The New Tetris 2x on the small cores (a slower phone's CPU)
        // 51.8 -> 60.3 fps, sound gaps 2257 -> 1, the lag level; Episode I Racer 2x 49.5 -> 52.9. It turns itself off where it gains
        // nothing and a game at full speed never starts it. Not the G52: its GPU alone was too slow in every scene tried.
        // 3 (2026-12-27): from the first frame in a game it helped before, and within the first seconds after a load where the
        // two halves don't fit. Gauntlet Legends 2x, limit on: sound gaps in the first 10 seconds 73-170 -> 20-25 once kept.
        if (mali && f.model == 57) add(Setting("N64_PRESENT_LATER", "3", false, "Mali-G57: a present thread while the game runs behind, from a load on"))
        // Tiles hidden behind a nearer triangle of the same pass are not shaded (core N64_RDP_TILE_HIDE=1, 2026-12-22), on every
        // GPU at every Resolution: GoldenEye +10 to +29% on nearly every device, Perfect Dark and Ocarina of Time next, the
        // rest level. A game that gains nothing rests from it. Measured on the Adreno 6xx to 830 and the G52, G57 and G615.
        add(Setting("N64_RDP_TILE_HIDE", "1", false, "hidden tiles are not shaded"))
        // The faster shaders for GPUs without 16-bit storage buffers (Adreno 610-640, 2026-12-22): 8/16-bit arithmetic, setup data
        // through texel buffers (above 1x too) and the blend shortcuts. The core checks the feature itself and leaves them off
        // where the GPU has 16-bit storage. RG 55G1 1x +5-47%, 2x 0-27%. Not other vendors: none without it was measured.
        if (adreno) for (k in listOf("N64_RDP_SMALL_ARITH" to "1", "N64_RDP_TEXEL_DATA" to "1", "N64_RDP_TEXEL_DATA_UP" to "1", "N64_RDP_NATIVE_BLEND" to "4"))
            add(Setting(k.first, k.second, false, "Adreno: faster shaders without 16-bit storage"))
        // Screens a little off 60 Hz (2026-12-11, as RetroArch does): timed pacing follows a panel up to 2% off the game's
        // rate (N64_PACE60_NEAR=2, was 1%) and the sound follows it (N64_AUDIO_DRIFT=0.02), so the game runs that much fast
        // with its pitch. RG 55G1 (61.00 Hz, its only mode) with the adaptive lead: Banjo 86.7 -> 2.5 stutters a minute,
        // GoldenEye 58.8 -> 3.1, at 60.9 fps and ~26 cents high (reviews/rg55g1-near2-2026-12-10.md). By the screen's rate,
        // not the device: a panel within 1% was already timed.
        add(Setting("N64_PACE60_NEAR", "2", false, "pacing follows a screen up to 2% off 60 Hz"))
        add(Setting("N64_AUDIO_DRIFT", "0.02", false, "sound follows the screen up to 2%"))
        // Lazy waking of parallel-RDP's command worker (core, on unless 0) stays on for Adreno only (2026-11-07):
        // Portal +4.4%, Duo +3.0%, compat 82/82 on both. Other GPUs were not measured with it.
        if (!adreno) add(Setting("N64_RDP_RING_LAZY", "0", false, "not Adreno: lazy RDP worker off"))
        // The recompiler's compile thread on Mali (2026-11-08): Flip MK64 race start worst
        // frame 88-90 -> 45 ms, speed -0.4% (flip-drcthread4). Adreno lost on worst frames (odin3-drcthread4).
        if (mali) add(Setting("N64_DRC_THREAD", "1", false, "Mali: recompiler compile thread"))
        // And on the Adreno 6xx (2026-12-25), where blocks are compiled at once for 500 ms after a full invalidation (a state
        // load, N64_DRC_SETTLE_MS) so that second doesn't run in the interpreter. Tony Hawk 2, limit on, audio underruns while
        // it has sound, off -> on (medians): 650 2x 34 -> 2, 610 1x 142 -> 26; 613 1x 95 -> 68 over the whole play. Conker and
        // The New Tetris level, speed the same. The Adreno 830 at 4x was level, so off there.
        // The 7xx too (2026-12-26, same game, after the first 5 s): 710 2x 122 -> 53 (49 -> 6 with N64_PIN_BOOST in both),
        // 735 2x 9 -> 0, 740 4x 10 -> 1; 722 4x at the scene change 35 s in 7-108 -> 0 (the rest there is GPU time). Conker
        // level on all four. The 720-732 and 750 follow the measured ones, not measured themselves.
        if (adreno && f.model in 600..799) {
            add(Setting("N64_DRC_THREAD", "1", false, "Adreno 6xx-7xx: recompiler compile thread"))
            add(Setting("N64_DRC_SETTLE_MS", "500", false, "Adreno 6xx-7xx: blocks compiled at once after a state load"))
        }
        // The 7xx compile thread helps in play, but interpreting boot blocks
        // as it starts costs 10-17 ms on the 740. Compile those on the
        // emulation thread until the first VI. State loads keep their own rule.
        if (adreno && f.model in 700..799)
            add(Setting("N64_DRC_BOOT_SYNC", "1", false, "Adreno 7xx: compile boot blocks before the first VI"))
        // The recompiler's jump cache (core, on unless 0; work order item 13) stays on for Adreno only: Duo +1.6%
        // uncapped, 82/82 (duo-jc1, duo-jc-compat); Odin 3 flat (odin3-jc). The Flip lost Conker -5.8% and GoldenEye
        // -9.6% (flip-jc), so not on Mali; other GPUs were not measured with it.
        if (!adreno) add(Setting("N64_DRC_JCACHE", "0", false, "not Adreno: recompiler jump cache off"))
        // Smoother timing (CountPerOp=1) for the games that lag on hardware, strong devices only (2026-11-06;
        // compat passed on the Odin 3 and Portal): Adreno 730 and up. The host picks the games (kSmootherGames).
        if (adreno && f.model >= 730) add(Setting("N64_SMOOTHER", "1", false, "Adreno 730+: smoother timing"))
        // RDP CPU copy (core N64_RDP_CPUCOPY + _ANSWER, 2026-11-24): on a slow GPU the CPU draws a
        // copy of the RDP's work and answers the game's read-backs from it instead of waiting for the GPU. Only Adreno
        // 610-640 gain (RG 55G1 Conker +37%); fast GPUs gain nothing and pay the CPU cost. The host picks the games
        // (kCpuCopyGames).
        if (adreno && f.model in 600..649) add(Setting("N64_CPU_COPY_GPU", "1", false, "Adreno 610-640: RDP CPU copy for its games"))
        // Smart sync's copy alias (core N64_RDP_SMART_COPY_ALIAS=1, default since 2026-12-08): SI DMA, SP DMA
        // and the recompiler's code check go through RDRAM's second mapping when their range misses every byte the RDP
        // drew, instead of waiting for the GPU. Copy alias off -> on, 1x, our Turnip, 3 rounds: RG 55G1 (613) uncapped OoT
        // 84.6 -> 92.0 fps, Cruis'n USA 71.1 -> 84.3, Pokemon Snap level; Duo Lite (610) capped OoT 35.3 -> 42.4, Cruis'n USA
        // 32.5 -> 38.2, Snap level; short list 23/23 on both. It changes where the CPU reads and writes, not the GPU's work,
        // so the system driver gets it too. Mali too (2026-12-10): uncapped 1x, New Tetris +38% (RG353P) / +70% (Pocket
        // Block), Cruis'n USA +24% on both, RG 476H Cruis'n +23% / New Tetris +7%, the rest level, pictures the same;
        // capped 1x, 3 rotated rounds: Pocket Block New Tetris 34 -> 60.5 fps, Cruis'n 138-178 -> 79-110 stutters a minute;
        // Flip (G52) New Tetris 47-49 -> 60 fps (564-608 -> 7-8 stutters a minute), Cruis'n 132-156 -> 12-16; PD, Snap,
        // Banjo, OoT flat. Not the Adreno 650 and up for every game: on the Duo (722) at 4x capped, Ocarina of Time showed
        // its picture 13 ms later with it (poll->display 15.0 -> 28.2 ms, 3 plays each, 2026-12-25). The New Tetris: below.
        // Perfect Dark on smart sync on every Mali (host N64_SYNC_GAMES, 2026-12-14): async there leaves the async DMA guard
        // draining the GPU for the game's RSP DMA writes beside its 320x1 depth-row copies, ~2 waits a scanout over ~5 render
        // passes; smart sync draws 3 passes and waits once, for the CPU's depth read. Uncapped, PD bench state, 3 rounds,
        // async -> sync: RG353P (G52) 1x 45.0 -> 49.2 fps, 2x 12.3 -> 13.1; Pocket Block (G52) 1x 75.8 -> 86.0, 2x 30.3 -> 32.2;
        // Flip (G52) 1x 110.7 -> 118.0, 2x 33.7 -> 34.9; RG 476H (G57) 1x 184.7 -> 207.3, 2x 73.1 -> 76.2. Frame-locked
        // (frame 630 picture + RDRAM hash every 60 frames): async and sync identical on the 476H and the Pocket Block.
        // Adreno already runs every game synchronous (below).
        if (mali) add(Setting("N64_SYNC_GAMES", "NPD", false, "Mali: Perfect Dark on smart sync"))
        if (mali || (adreno && f.model in 600..649)) add(Setting("N64_RDP_SMART_COPY_ALIAS", "1", false, if (mali) "Mali: smart sync copy alias" else "Adreno 610-640: smart sync copy alias"))
        // The New Tetris on the 722: the copy alias and two frames in flight, at every Resolution (host N64_COPY_ALIAS_GAMES and
        // N64_IN_FLIGHT2_GAMES, 2026-12-25). Duo, 4x capped, 3 plays: 57.2 -> 60.0 fps, 881 -> 0 sound gaps a play, poll->display
        // 32.1 -> 33.5 ms (longer with the alias alone: the CPU no longer waits inside the frame and runs ahead of a GPU that is
        // nearly full); 60 fps before and after at 2x (21.0 -> 19.8 ms) and 1x (21.2 -> 15.9 ms).
        if (adreno && f.model == 722) {
            add(Setting("N64_COPY_ALIAS_GAMES", "NRI", false, "Adreno 722: smart sync copy alias in The New Tetris"))
            add(Setting("N64_IN_FLIGHT2_GAMES", "NRI", false, "Adreno 722: two frames in flight in The New Tetris"))
        }
        // parallel-RDP synchronous on Adreno: async there gives black screens (Yoshi's Story, Resident Evil 2, Cruis'n
        // USA) or halts (New Tetris), and sync costs ~1-2 ms a frame. On Mali sync can cost a third of the frame
        // rate, so async plus kSyncRdpGames.
        if (adreno) add(Setting("mupen64plus-parallel-rdp-synchronous", "True", true, "Adreno: parallel-RDP synchronous"))
        // Pipeline pre-build on Adreno too (shader-prep 1221 branch, after the audio lane's pre-build A/B 2026-12-21: with
        // the core's 1 s limit it cut cold-start underruns on the 650, 722 Turnip and stock, 735, 740 and 830 stock and
        // never made a warm start worse; ~1.0-1.3 s held picture only after a cache loss). It was off since 2026-11-07
        // (portal-pbfirst: ~0.6 s stall at a cold start, before the wait limit existed).
        // Still off on the Adreno 6xx (2026-12-22): Conker's opening after a finished library warm-up, first 5 s, pre-build on / off /
        // the build before: AIR X Pro (650) 2x 36 / 49 / 49 fps, GPU 12.0 / 6.3 / 6.3 ms a frame; Duo Lite (610) 1x 23-24 / 29 / 29
        // fps, 29-30 / 23.6 / 23.8 ms. The warm-up alone leaves no stalls there. The 735 is 59 fps on or off. The rest of the 6xx
        // keep it off with them. Only game starts read it, not the warm-up.
        if (adreno && f.model in 600..699) add(Setting("N64_RDP_PREBUILD", "0", false, "Adreno 6xx: pipeline pre-build off"))
        // GPU clock held while the game makes the CPU wait on the GPU (host N64_GPU_TURBO=3: a KGSL power constraint
        // at 10+ smart-sync waits a second, off after 5 quiet seconds; 2026-11-17). The governor
        // keeps the GPU low through wait-bound frames. Odin 2 Portal in Standard mode at 4x (o2p-turbo3b): Cruis'n USA
        // 50.4-57.1 -> 58.8-59.6 fps, frames over 33 ms 502-1,518 -> 128-264, game 24 1,299 -> 0-1, game 38 264-497 ->
        // 222-229; 2x unchanged (already full speed); none worse. Cost (o2p-heat-oot4x, OoT 4x, 10 min each): 3.78-3.89
        // -> 3.92-3.98 W (+0.1-0.2 W), no GPU or battery temperature difference, 6,002-7,600 -> 0 frames over 33 ms.
        // Odin 3 4x and Duo 2x: no change either way (their GPU already runs at full clock). KGSL only, so Adreno only.
        if (adreno) add(Setting("N64_GPU_TURBO", "3", false, "Adreno: GPU clock held while the game waits on it"))
        // The test that lets the held clock go ends at its second long frame, and the next one waits longer (host
        // N64_PIN_CHECK=1). Adreno 650 at 2x, 2026-12-22, eight games, two 60 s plays each: stutters 130 -> 90 (Retroid
        // Pocket 5) and 252 -> 98 (Mangmi AIR X Pro), uncapped speed and RAM equal, the clock no higher in games that run
        // at the low one. Level on the 613, 722, 735, 740 and 830, which hold the clock longer with it: not there.
        if (adreno && f.model == 650) add(Setting("N64_PIN_CHECK", "1", false, "Adreno 650: short GPU clock tests"))
        // The clock raised inside the frame that needs it, half a second at a time, in place of that rule and its tests (host
        // gpu_clock_boost.h). Tony Hawk 2 at 2x: sound gaps a play 112-124 -> 38-47 and slowest frame 89 -> 70 ms on the
        // Adreno 710 (TG4070, 2026-12-25), mean clock 492-505 -> 503-526 MHz.
        // Not on the 830: no gaps to save there, and the clock went up (4x, 692 -> 732 MHz). Not on the 650 until its power is
        // measured: 52-59 -> 14-17 gaps there (AIR X Pro, 2x), but the mean clock went from 377 to 482 MHz.
        if (adreno && f.model == 710) add(Setting("N64_PIN_BOOST", "1", false, "Adreno 710: GPU clock raised inside the frame"))
    }

    /**
     * parallel-RDP's highest upscale before the storage buffer range. The Adreno 722 had a 2x cap until 2026-12-09 (4x
     * dropped geometry on the Turnip builds of 2026-11); the 12-09 check (duo4x2) drew 4x right on our Turnip and the
     * system driver alike, so it runs to 4x like every a6xx/a7xx (the 128 MB storage buffer range caps 8x to 4x).
     */
    fun upscaleTop(f: Family, customDriver: Boolean = false, driver: Driver? = null): Pick<Int> = when {
        // ARMSX2's Turnip on an Adreno 8xx draws 8x right (2026-12-12, o3p8x / o3p8xc on the Odin 3 Portal's 830: 23 short
        // games from boot match the system driver at 4x and 8x; uncapped +3.2% at 8x, o3p8xs), so it may be picked at 8x
        // there. Auto still takes the system driver for 4x and 8x on a8xx (capped 4x play no better on ours).
        f.vendor == Vendor.ADRENO && f.model in 800..899 && customDriver && driver == Driver.JOEY64 -> Pick(8, "Joey64 Turnip on Adreno 8xx: 8x")
        // Other Turnip builds on Adreno drew nothing past a 128 MB upscaled RDRAM buffer, whatever they report (Adreno 830:
        // 2047 MB, black at 8x, odin3-t8-*, 2026-11-09), so 4x there.
        f.vendor == Vendor.ADRENO && customDriver -> Pick(4, "Turnip on Adreno: 4x")
        else -> Pick(9, "9x")
    }

    /** Resolve after probing the selected driver. Driver selection still uses the requested scale. */
    fun effectiveUpscale(requested: com.joeysretro.joey64.video.ResStep, f: Family, custom: Boolean, driver: Driver?,
                         storageRangeMb: Int): com.joeysretro.joey64.video.ResStep {
        val top = upscaleTop(f, custom, driver).value
        // The upscaled RDRAM is 8 MB for each sample of an N64 pixel. A step that doesn't fit goes to 8x, 4x, 2x or 1x, so
        // a saved 8x plays at what it did before the steps between them.
        fun fits(s: com.joeysretro.joey64.video.ResStep) = s.whole <= top && (storageRangeMb <= 0 || 8 * s.samples <= storageRangeMb)
        if (requested.native || fits(requested)) return requested
        return com.joeysretro.joey64.video.ResStep.FALLBACK.firstOrNull { it.samples < requested.samples && fits(it) } ?: com.joeysretro.joey64.video.ResStep.NATIVE
    }
}

/**
 * The start-up trial (README item 38 b; one try per driver since 2026-11-15
 * and say on screen what happens: gputry mockup).
 * Auto's drivers for a GPU ([GpuRules.chain]) are a trial until a game has shown a picture with one. Level n is the
 * chain's n-th driver with parallel-RDP; level [top] (the chain's length) is GLideN64 on the system driver. A level
 * fails when its driver can't load or lacks what parallel-RDP needs ([fail], before the game loads), when no picture
 * shows in time ([fail], from the game screen's watch), or when the start dies before a picture ([decide] finds the
 * start counted and not drawn: "the emulator stopped"). Each failure moves to the next level at once, and the game
 * screen restarts with it. Kept per install (an update tries Auto again) and per system GPU, with what each level did,
 * for the card and the reports. Only Auto's choice is tried: a driver or renderer picked in Settings or by a dev
 * switch is the user's.
 */
class GpuTrial(private val store: Store, private val install: String, private val systemGpu: String, val top: Int = 2,
               /** This start's game (ROM MD5), for the second-game rule; null: every failure counts for every game. */
               private val game: String? = null) {
    /** SharedPreferences in the app; a map in the tests. Writes must be on disk before put returns (a crash follows). */
    interface Store {
        fun get(key: String): String?
        fun put(key: String, value: String?)
        fun keys(): Set<String>
    }

    private val key = "trial|$install|$systemGpu"
    private val histKey = "hist|$install|$systemGpu"
    /** The start counted before its picture ("level:game"): found by the next [decide], it died before one. */
    private val pendKey = "gpend|$install|$systemGpu"
    /** Which games failed at each level ("level:md5,md5;..."), for the second-game rule. */
    private val susKey = "gsus|$install|$systemGpu"
    /** As [susKey], only failures seen for sure: no picture, or a crash on Android's record (not a start that was just cut off). */
    private val seenKey = "gseen|$install|$systemGpu"
    private val gamePrefix = "gtrial|$install|$systemGpu|"
    /** The level whose last start ended for low memory and wasn't counted: a second such end in a row counts. */
    private val memKey = "gmem|$install|$systemGpu"
    /** When [begin] ran (ms, [clock]): a low-memory end older than it was another process's. */
    private val pendAtKey = "gpendat|$install|$systemGpu"
    /** The process [begin] ran in: only that process's own low-memory end lets the start off (0.2.16 audit). */
    private val pendPidKey = "gpendpid|$install|$systemGpu"
    /** The start was left before its picture ([leave]) and the game is being closed. */
    private val quitKey = "gpquit|$install|$systemGpu"
    /** Wall clock for [begin]; a fixed one in the tests. */
    var clock: () -> Long = { System.currentTimeMillis() }
    /** This process's id for [begin]; 0 in the tests unless set. */
    var pid: () -> Int = { 0 }
    private fun gameKey(g: String) = gamePrefix + g

    /** [told]: the end card (no driver worked) was answered, so it isn't shown again. */
    private data class State(val level: Int, val fails: Int, val good: Boolean, val told: Boolean = false)

    private fun read(): State {
        val p = store.get(key)?.split(',')
        return State(p?.getOrNull(0)?.toIntOrNull() ?: 0, p?.getOrNull(1)?.toIntOrNull() ?: 0, p?.getOrNull(2) == "good",
            p?.getOrNull(3) == "told")
    }

    private fun write(s: State) = store.put(key, "${s.level},${s.fails},${if (s.good) "good" else "trial"}${if (s.told) ",told" else ""}")

    /** A game's own level, above the GPU's after it failed there alone (level to good). */
    private fun gameState(g: String): Pair<Int, Boolean>? = store.get(gameKey(g))?.split(',')?.let { p ->
        p.getOrNull(0)?.toIntOrNull()?.let { it to (p.getOrNull(1) == "good") }
    }

    /** This start's level and whether it is known good there; [own]: the game's own level, not the GPU's. */
    private data class At(val level: Int, val good: Boolean, val own: Boolean)

    /** The level for other games and their shader warm-up. A single game's failure only moves [at] for that game. */
    fun deviceLevel(): Int = read().level

    private fun at(s: State): At {
        val gs = game?.let { gameState(it) }
        return if (gs != null && gs.first > s.level) At(gs.first, gs.second, true) else At(s.level, s.good, false)
    }

    private fun suspects(from: String = susKey): Map<Int, Set<String>> = store.get(from).orEmpty().split(';').mapNotNull { e ->
        val i = e.indexOf(':'); if (i <= 0) null else e.substring(0, i).toIntOrNull()?.let { it to e.substring(i + 1).split(',').filter { g -> g.isNotEmpty() }.toSet() }
    }.toMap()

    private fun addSuspect(to: String, level: Int, g: String) {
        val sus = suspects(to)
        store.put(to, (sus + (level to (sus[level].orEmpty() + g))).entries.sortedBy { it.key }
            .joinToString(";") { "${it.key}:${it.value.joinToString(",")}" })
    }

    /** What each failed level did, oldest first: level to reason ("no picture", "the emulator stopped"...). */
    fun history(): List<Pair<Int, String>> = store.get(histKey).orEmpty().split(';').mapNotNull { e ->
        val i = e.indexOf(':'); if (i <= 0) null else e.substring(0, i).toIntOrNull()?.let { it to e.substring(i + 1) }
    }

    private fun addHistory(level: Int, reason: String) {
        val clean = reason.replace(Regex("[;:\\n]"), " ").take(60)
        store.put(histKey, (history() + (level to clean)).joinToString(";") { "${it.first}:${it.second}" })
    }

    /**
     * Level [level] failed for [g] ([reason]). Second-game rule (2026-12-06; report 826: one bad
     * dump that never draws stepped a Galaxy S21 through all 9 drivers to GLideN64 for every game): a game that fails
     * in play only moves itself to the next level; the GPU's level moves on when a second, different game has failed
     * at that level too. [g] null (a driver that doesn't load or lacks what parallel-RDP needs, or no game known):
     * no game would run it, so the GPU's level moves on at once. False at the lowest level.
     * [seen]: a picture that stayed black or a recorded crash, so the same game drawing on a later driver says it was this
     * driver ([drew]).
     */
    private fun failAt(level: Int, g: String?, reason: String, seen: Boolean = true): Boolean {
        if (level >= top) return false
        addHistory(level, reason)
        val s = read()
        val forAll = if (g.isNullOrEmpty()) true else {
            val others = suspects()[level].orEmpty() - g
            addSuspect(susKey, level, g)
            if (seen) addSuspect(seenKey, level, g)
            others.isNotEmpty()
        }
        if (forAll && !s.good && s.level == level) write(State(level + 1, 0, false, s.told))
        if (!g.isNullOrEmpty()) store.put(gameKey(g), "${level + 1},trial")
        return true
    }

    /**
     * The level this start runs at, after stepping down if the last start died before a picture; and what happened, for the log.
     * [memoryKillAt]: when Android ended the last main process for low memory (ApplicationExitInfo), else null. A start it
     * cut off before a picture after that start began isn't counted (the RG353P at 4x, 2026-12-12: each kill stepped Auto
     * down a driver, to GLideN64 for every game after two), once: a second in a row at the same level counts, as the
     * level itself may be what runs out of memory (rc4 audit).
     * [crashed]: whether Android recorded a crash of a process (its id) since a time. A start left before its picture
     * ([leave]) counts only then: the driver crashed while the game was closing. And only a start with one is held against
     * the driver once the same game draws on another ([drew]).
     */
    fun decide(memoryKillAt: Long? = null, killedPid: Int? = null, crashed: (pid: Int, since: Long) -> Boolean = { _, _ -> false }): Pick {
        // Records of earlier installs or system drivers never apply again (the key changed): drop them. The same GPU's
        // other key stays (GpuRules.trialKey: another resolution whose chain starts with another driver).
        for (k in store.keys()) if (k.substringBefore('|') in RECORDS && !sameRecords(k, install, systemGpu)) store.put(k, null)
        var stepped = false
        var memoryKill = false
        val left = store.get(quitKey) != null
        if (left) store.put(quitKey, null)
        store.get(pendKey)?.let { p ->
            store.put(pendKey, null)
            val i = p.indexOf(':')
            val lv = p.substring(0, i.coerceAtLeast(0)).toIntOrNull()
            val at = store.get(pendAtKey)?.toLongOrNull()
            store.put(pendAtKey, null)
            // The low-memory end must be the start's own process: a driver crash, then Android ending the launcher in the
            // background for memory, let the crash off before (0.2.16 audit, low).
            val startPid = store.get(pendPidKey)?.toIntOrNull()
            store.put(pendPidKey, null)
            // Left by the player and no crash on record: Android ended the closing game, not the driver's doing.
            if (left && (at == null || startPid == null || !crashed(startPid, at))) return@let
            val samePid = killedPid == null || startPid == null || startPid == killedPid
            val forgive = lv != null && memoryKillAt != null && at != null && memoryKillAt >= at && samePid && store.get(memKey) != lv.toString()
            store.put(memKey, if (forgive) lv.toString() else null)
            if (forgive) memoryKill = true
            else if (lv != null && failAt(lv, p.substring(i + 1).ifEmpty { null }, STOPPED,
                    seen = at != null && startPid != null && crashed(startPid, at))) stepped = true
        }
        val s = read()
        val a = at(s)
        val what = when {
            a.good -> "known good at level ${a.level}${if (a.own) " (this game's own)" else ""}"
            stepped -> "stepped down to level ${a.level}${if (a.own) " for this game" else ""} after a start that died before a picture"
            memoryKill -> "trial at level ${a.level}: the last start was ended for low memory before a picture, not counted"
            a.level >= top -> "level ${a.level} (the lowest)"
            a.own -> "trial at level ${a.level} for this game (the GPU's is ${s.level})"
            else -> "trial at level ${a.level}"
        }
        return Pick(a.level, what, a.good, history(), s.told, a.own)
    }

    /** [level]: this start's; [good]: a picture has shown at it; [history]: the failed levels before it; [told]: the end card was answered;
     * [gameOnly]: the game's own level, not the GPU's. */
    data class Pick(val level: Int, val what: String, val good: Boolean = false, val history: List<Pair<Int, String>> = emptyList(),
                    val told: Boolean = false, val gameOnly: Boolean = false) {
        /** A driver before this level stopped or drew nothing with a game, so what is new on this GPU stays off. */
        val fellInPlay: Boolean get() = history.any { it.first < level && (it.second == STOPPED || it.second == NO_PICTURE) }
    }

    /** Just before the game loads: counts the start as failed until [drew]. */
    fun begin() {
        val s = read()
        if (store.get(key) == null) write(s) // this install's record, from its first start ([carry] reads it)
        val a = at(s)
        store.put(quitKey, null)
        if (!a.good) { store.put(pendAtKey, clock().toString()); store.put(pendPidKey, pid().toString()); store.put(pendKey, "${a.level}:${game.orEmpty()}") }
    }

    /** The game didn't load (no ROM, the core refused it): not the GPU's doing, so the start doesn't count. */
    fun cancel() { store.put(pendKey, null); store.put(quitKey, null) }

    /**
     * The player left before a picture: the start doesn't count, unless closing the game crashes ([decide]). [cancel]
     * once it's closed. Before (reports 4116 and 4117, a PowerVR BXM-8-256) such a start was let off before the
     * core was closed, so a driver that crashes there was never counted and ran again at every start.
     */
    fun leave() { if (store.get(pendKey) != null) store.put(quitKey, "1") }

    /**
     * A picture showed: this level is good on this GPU from now on (or for this game, on its own level). A game on its own
     * level that was seen to fail on every driver before it, from the GPU's level on, has shown that they were the fault and
     * not the game: the GPU's level moves here too, so a second game doesn't wait through the same failure. Not when a game
     * drew on the GPU's level before, and not for GLideN64, which says nothing about a driver.
     */
    fun drew() {
        store.put(pendKey, null)
        store.put(memKey, null)
        val s = read()
        val a = at(s)
        if (a.own) {
            if (a.good || game == null) return
            store.put(gameKey(game), "${a.level},good")
            val seen = suspects(seenKey)
            if (!s.good && a.level < top && (s.level until a.level).all { game in seen[it].orEmpty() }) write(State(a.level, 0, true, s.told))
        }
        else if (!s.good) write(State(s.level, 0, true, s.told))
    }

    /**
     * This level can't work ([reason], for the card and the reports): the next start runs the next level, for every
     * game when [anyGame] (the driver doesn't load or lacks what parallel-RDP needs) or a second game has failed here,
     * else for this game alone. Returns false at the lowest level (nothing below it). Not for a level already good.
     */
    fun fail(reason: String, anyGame: Boolean = false): Boolean {
        val a = at(read())
        if (a.good) return false
        store.put(pendKey, null)
        // A driver that can't load on its own level for this game: the game moves past it too.
        if (anyGame && a.own && game != null && a.level < top) store.put(gameKey(game), "${a.level + 1},trial")
        return failAt(a.level, if (anyGame) null else game, reason)
    }

    /** A faster level was found ([GpuSpeed]): it's the good one from now on, for this game alone when it runs at its own level. */
    fun keep(level: Int) {
        val s = read()
        if (game != null && at(s).own) store.put(gameKey(game), "$level,good") else write(State(level, 0, true, s.told))
    }

    /**
     * After an update (no record for this install yet, a good one from an earlier install on this GPU): the trial
     * starts at [level], the driver Auto ran before (a faster one the speed check kept, say), instead of the chain's
     * first (review 2026-11-15: every update forgot a kept driver). It is still a trial: a failure moves on as usual,
     * and the speed check can try the levels above it again for this install. Call before [decide].
     */
    fun carry(level: Int) {
        if (level <= 0 || level >= top || store.get(key) != null) return
        val gpu = key.substringAfterLast('|')
        val earlierGood = store.keys().any { it.startsWith("trial|") && it != key && it.substringAfterLast('|') == gpu &&
            store.get(it)?.split(',')?.getOrNull(2) == "good" }
        if (earlierGood) write(State(level, 0, false))
    }

    /** The end card (no driver worked) was answered: it isn't shown again for this install and GPU. */
    fun told() { val s = read(); write(s.copy(told = true)) }

    /**
     * The trial's watch on the driver's shader compiles before the first picture (2026-12-01): a
     * first start with an empty pipeline cache spends seconds compiling (RG353P 12.3 s; Zero28 report 406, PowerVR GE8300,
     * was failed at the 10 s no-picture rule mid-compile and couldn't even be stopped). A poll where a compile is running,
     * or one finished since the last poll, is building time and doesn't count toward no picture, up to [maxMs] of it,
     * so a driver stuck in its compiler still fails. [raw] is NativeBridge.coreCompiling (-1: an older core, never building).
     */
    class CompileWait(private val maxMs: Long = BUILD_MAX_MS) {
        private var lastDone = -1L
        var buildingMs = 0L
            private set
        fun building(raw: Long, pollMs: Long): Boolean {
            if (raw < 0) return false
            val running = raw and 0xffff
            val done = raw ushr 16
            val moved = lastDone >= 0 && done != lastDone
            lastDone = done
            if ((running == 0L && !moved) || buildingMs >= maxMs) return false
            buildingMs += pollMs
            return true
        }
    }

    companion object {
        /** Compiling time before the first picture that doesn't count toward no picture (see [CompileWait]). */
        const val BUILD_MAX_MS = 120_000L
        /** Starts that die before a picture at one level before the next is tried (one since 2026-11-15). */
        const val FAILS = 1
        const val STOPPED = "the emulator stopped"
        const val NO_PICTURE = "no picture"
        const val NO_SWAPCHAIN = "no swapchain"
        /** What this class's store keys start with, before "|install|GPU key" (and "|game"). */
        private val RECORDS = setOf("trial", "hist", "gpend", "gpendat", "gpendpid", "gpquit", "gmem", "gsus", "gseen", "gtrial")

        /** Whether the store key [k] is of [install] and of [systemGpu]'s GPU, under either of its keys ([GpuRules.trialKey]). */
        fun sameRecords(k: String, install: String, systemGpu: String): Boolean {
            val p = k.split('|')
            return p.size >= 3 && p[1] == install && GpuRules.trialGpu(p[2]) == GpuRules.trialGpu(systemGpu)
        }
    }
}
