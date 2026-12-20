package com.castrolabs.kbrl.roulette

import com.castrolabs.kbrl.math.Money

internal fun u(units: Long): Money = Money.ofUnits(units)
internal fun pk(label: String): Pocket = Pocket.parseOrNull(label)!!
