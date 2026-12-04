package com.roto.core.export

import com.roto.core.json.JsonCodec

/** Writes a sheet's [SheetJson]. Reading one is not supported and fails with a [SheetJsonException]. */
object SheetJsonCodec : JsonCodec<SheetJson>(SheetJson.serializer(), "sheet JSON", ::SheetJsonException)
