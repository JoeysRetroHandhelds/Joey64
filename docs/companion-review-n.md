# Second-screen review of unassigned cartridges

[Per-copy results](companion-review-n.tsv) follow the 103 review rows of the regional inventory. None has a count in the supplied by-plays file, so ties retain input order. The row number counts review rows only. Each identity was checked against the decompressed big-endian image, including magic, header code, revision, MD5 and full SHA-256. No cartridge data or captures belong in this report.

- **own** means a new page is needed. Several dumps can share that work. A page named for comparison may only share a genre.
- **changes** means an existing page has a useful layout but the observations identify work beyond a verified small edit.
- **fits** means the page can be used with the recorded identity and any verified adjustments.

## How to read the evidence

The baseline is app commit 1d7cf53fb. Each image was compared with the 306 page definitions and their exact cartridges, including full hashes already present in copies. The page_checked column identifies the comparison discussed in the row.

The three hit counts are leads for locating shared data. For each reference, search the entire candidate ROM for 64-byte windows from the reference body (every 16 KiB from 0x2000), title banks and play banks. For raw banks sample at image and series offsets plus 0, 32 and 80 bytes. For compressed banks sample the bank start plus 0, 32, 80 and 128 bytes. Skip low-diversity windows (under nine distinct bytes or a constant first word), resident raw data assembled from RAM chunks at offset zero, and zero-offset compressed banks. Repeated windows count separately. Common library code and padding can match across unrelated titles. Zero hits do not exclude recompressed or resident graphics.

On PC, run the cached interpreter with parallel RSP and RDP at 1x, controller pak and a clean save directory. Wait 350 refreshes, then press Start three times, A nine times, Start once and A seven times. Hold each button for seven refreshes and release for 113. Inspect screen samples every 170 refreshes for artwork, lettering and scene changes. Counts reflect captures available from the runner. Observations describe reached scenes only. A setup or story screen does not establish gameplay coverage.

At 350-refresh intervals, compare direct integer and float fields within the first 4 MiB of byte-normalized RAM with the reference ranges. Skip pointer chains and other transformed fields. min_invalid is the fewest out-of-range reads in a sample. max_nonzero_in_range counts the most in-range nonzero reads in one sample. last_invalid_examples gives up to three field names from the last sample. Zero-filled memory can pass broad ranges. These checks screen for mismatches and never authorize a page by themselves.

Coverage is PC cartridge review only. No device, renderer change or performance claim.

## Totals

Across 103 images and 91 codes, 90 images need new pages and 13 need substantial changes. No copy qualified for a direct match or a small change. The table counts 1,186 screen captures and 721 RAM samples from the uniform pass. Extra play checks for NF2P, NJLJ, both NPSJ revisions, NMJJ and NVPJ inform the observations and are excluded from those counts. Addresses are hexadecimal unless explicitly marked decimal. Similarity counts between review rows use the earlier image as the reference.
