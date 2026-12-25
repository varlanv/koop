package com.varlanv.koop.engine

/** A remembered file hash, with the file state it belongs to. */
class SourceEntry(val modifiedNanos: Long, val size: Long, val hash: String)
