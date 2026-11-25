package com.midknightltd.highwaterlist.data

import com.midknightltd.hybridkit.text.plainAnswer

/*
 * A model answers in Markdown ("1. **Circle**"). Each field a screen shows is made plain where the answer comes in, so
 * every screen, file and export gets the words without the marks (as the web's modelWords.ts). The person's own words
 * and the booklet's quotes are never changed.
 */
fun plainText(s: String): String = plainAnswer(s).trim()

/** One name or title: no list dot either. */
fun plainName(s: String): String = plainText(s).removePrefix("•").trim()
