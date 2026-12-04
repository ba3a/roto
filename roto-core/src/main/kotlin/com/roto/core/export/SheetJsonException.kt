package com.roto.core.export

import java.io.IOException

/** A sheet's JSON that cannot be handled. */
class SheetJsonException(message: String, cause: Throwable? = null) : IOException(message, cause)
