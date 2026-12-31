package com.cashvision.app

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable data object Home : NavKey
@Serializable data object Scan : NavKey
@Serializable data object Wallet : NavKey
@Serializable data class Payment(val initialBillRupees: Int? = null) : NavKey
@Serializable data object Settings : NavKey
@Serializable data object Tutorial : NavKey
@Serializable data object Mrp : NavKey
@Serializable data object History : NavKey
