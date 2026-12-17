package com.joeysretro.joey64.launcher.library

/**
 * Game codes for ROMs whose header has none: betas and prototypes dumped with a blank code (the four bytes at 0x3B
 * zero), keyed by their header CRCs. Without a code they missed everything a game gets by it, in the app (crop, players,
 * the microphone question) and, through N64_GAME_CODE, in the core and host (the Voice Recognition Unit, the save type,
 * the per-game renderer and RSP lists). Each is its release's code, from a scan of 1,216 ROMs for copies that missed their
 * release's settings (2026-12-09). Two with zero CRCs aren't listed, since a zero CRC names no one ROM.
 */
object RomCodes {
    private val BY_CRC: Map<Long, String> = listOf(
        0x40066883L to 0x9375D98FL to "NAYE", // Aidyn Chronicles - The First Mage (USA) (Beta) (2000-02-10)
        0xFC8BED44L to 0xD640D904L to "NAYE", // Aidyn Chronicles - The First Mage (USA) (Beta) (2000-05-09)
        0x8EAA1A2CL to 0x61C09930L to "NAYE", // Aidyn Chronicles - The First Mage (USA) (Beta) (2000-12-05)
        0x67DD8AABL to 0xC7FBD3FFL to "NB4E", // Bassmasters 2000 (USA) (Beta)
        0xB669C3CFL to 0xD8433AC9L to "NBPP", // Blues Brothers 2000 (Europe) (En,Fr,De,Es,It,Nl) (Beta) (2000-01-15) (#20)
        0x96BA4EFBL to 0xC9988E4EL to "NDAJ", // Derby Stallion 64 (Japan) (Beta) [b]
        0x7C53D0CBL to 0x0F34879AL to "NDEE", // Destruction Derby 64 (USA) (Beta) (1998-07-31)
        0x8E06B6A1L to 0xFE486035L to "NDUE", // Duck Dodgers Starring Daffy Duck (USA) (En,Fr,Es) (Beta 1)
        0x59B4F567L to 0xAA977143L to "NDUE", // Duck Dodgers Starring Daffy Duck (USA) (En,Fr,Es) (Beta 2) (2000-03-07)
        0x8107C330L to 0x64380CB7L to "NWIE", // ECW Hardcore Revolution (USA) (Beta)
        0x254CC736L to 0x6F5C721BL to "NGVE", // Glover (USA) (1998-07-16) (Beta) [b]
        0x59C92A8DL to 0xECBE9F83L to "NHCE", // Hercules - The Legendary Journeys (USA) (Beta 1)
        0xCAF12C9EL to 0x5B8F60F9L to "NWSP", // International Superstar Soccer '98 (Europe) (Beta) (1998-03-02)
        0xC56BC5F8L to 0xEB4ED65DL to "NP4J", // Jikkyou Powerful Pro Yakyuu 4 (Japan) (Beta) (1996-11-30)
        0x06335838L to 0x5BADDB76L to "NMEE", // Mace - The Dark Age (USA) (Beta)
        0x27C985A8L to 0xED7CE5C6L to "NM6E", // Mega Man 64 (USA) (Beta)
        0x6B6E4DB1L to 0xA64296C9L to "NWKX", // Michael Owen's WLS 2000 (Europe) (En,Fr,De,Es,It) (Beta)
        0x1FD93FBBL to 0xF089ACBAL to "NB9E", // NBA Jam 99 (USA) (Beta) (1998-09-25)
        0xC5BEDE87L to 0x88A21FACL to "NCEE", // Nuclear Strike 64 (USA) (1999-09-21) (Beta)
        0x7A222A3BL to 0x032CFF25L to "NCEE", // Nuclear Strike 64 (USA) (Beta) (Earlier)
        0xAB02E82BL to 0xBA412FC7L to "NPGJ", // Pikachuu Genki de Chuu (Japan) (Beta)
        0xC18DCDD2L to 0x9603173CL to "NROE", // Road Rash 64 (USA) (Beta 1)
        0x9D5E7656L to 0xB3D7C69DL to "NRGE", // Rugrats - Scavenger Hunt (USA) (Beta) (1999-04-02)
        0x7E42287CL to 0x00B9E8EFL to "NPRP", // South Park Rally (Europe) (Beta) (2000-01-08)
        0x95DD459FL to 0x4A9DC24DL to "NS6J", // Star Soldier - Vanishing Earth (Japan) (En) (Beta) (1998-03-10)
        0xBC9B2CC3L to 0x4ED04DA5L to "NSQE", // StarCraft 64 (USA) (Beta)
        0x944FAFC4L to 0xB288266AL to "NSPP", // Superman (USA) (Beta) (1998-09-06)
        0x4589A698L to 0x03407B78L to "NTTP", // Tonic Trouble (Europe) (Beta)
        0xE7641245L to 0xDB045341L to "NTQE", // Tony Hawk's Pro Skater 2 (USA) (Beta) (2001-04-20)
        0x404E8D71L to 0x7A07DD64L to "NTQE", // Tony Hawk's Pro Skater 2 (USA) (v012) (Beta) (2001-06-04)
        0x75FBDE20L to 0xA3189B31L to "NGBE", // Top Gear Hyper-Bike (USA) (Beta)
        0x996113ABL to 0xB5699D5FL to "NRCE", // Top Gear Overdrive (USA) (Beta)
        0xEFDF9140L to 0xA4168D6BL to "NL2P", // Top Gear Rally 2 (Europe) (Beta) (1999-08-31)
        0xD124DBB7L to 0x7C9FF5E5L to "NTKP", // Turok 3 - Shadow of Oblivion (Europe) (Beta) (2000-05-31)
        0xE47279B5L to 0xE70E7D2EL to "NTKE", // Turok 3 - Shadow of Oblivion (USA) (Beta) (2000-05-03)
        0x7BFEE838L to 0xAAC6603CL to "NW4E", // WWF No Mercy (USA) (Beta) (2000-06-xx)
        0x24784E97L to 0xE0D245DBL to "NW4E", // WWF No Mercy (USA) (Beta) (2000-07-19)
        0x8A0AE9D6L to 0xCE038A9DL to "NW4E", // WWF No Mercy (USA) (Beta) (2000-09-11)
    ).associate { (crcs, code) -> (crcs.first shl 32 or crcs.second) to code }

    /** The release code for a ROM with a blank header code and these header CRCs, or null. */
    fun of(crc1: Long, crc2: Long): String? = BY_CRC[crc1 shl 32 or crc2]

    /** Every code listed (tests). */
    internal val codes: Collection<String> get() = BY_CRC.values
    internal val size: Int get() = BY_CRC.size
}
