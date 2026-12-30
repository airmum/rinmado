package app.rinmado.palette

import java.io.File

/** An explicit candidate directory allows visual review before any golden is replaced. */
internal fun previewFile(relative: String): File =
    File(System.getProperty("rinmado.previewCandidates", "src/test/screenshots"), relative)
