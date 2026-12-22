package com.roto.core.seed

import java.io.IOException

/** A seed that was not made; the file it would have gone into is left as it was. */
class SeedException(message: String, cause: Throwable? = null) : IOException(message, cause)
