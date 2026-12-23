package com.hinata.fitlog.domain

import com.hinata.fitlog.data.entity.StrengthRecordWithSets
import java.time.LocalDate

/** その日に記録した種目の名前。おすすめに「済み」を付けるのに使う */
fun exercisesDoneOn(records: List<StrengthRecordWithSets>, date: LocalDate): Set<String> =
    records.filter { it.record.date == date.toString() }.mapTo(mutableSetOf()) { it.record.ex.trim() }
