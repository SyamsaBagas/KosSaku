package com.bumbuhabang.kossaku.ui

import androidx.lifecycle.ViewModel

/**
 * Menyimpan state UI & draft input sementara di level Activity agar bertahan saat rotasi layar
 * (Portrait <-> Landscape) atau pergantian tema (Terang <-> Gelap).
 */
class UiDraftViewModel : ViewModel() {

    // Dashboard screen state
    var dashboardTabIndex: Int = 1 // 0=INSIGHT, 1=TRANSAKSI, 2=RIWAYAT
    var txFilter: String = "all"
    var txPeriodFilter: String = "all"
    var txSearchQuery: String = ""
    var isTxSearchVisible: Boolean = false
    var showAllTransactions: Boolean = true

    sealed class DashboardDialogDraft {
        data class AddTransaction(
            var editingTxId: Long? = null,
            var isExpense: Boolean = true,
            var amountText: String = "",
            var descriptionText: String = "",
            var expenseCategory: String = "makan",
            var incomeCategory: String = "kiriman",
            var selectedDateMillis: Long? = null,
            var imagePath: String? = null,
            var originalImagePath: String? = null
        ) : DashboardDialogDraft()

        data class SetupBudget(
            var selectedCycleType: String = "bulanan",
            var selectedWeekday: Int = 1,
            var pickedCustomDateMillis: Long = 0L,
            var expandedCategoryName: String? = null,
            var budgetText: String = "",
            var currentBalanceText: String = "",
            var brankasText: String = "",
            var fixedCostText: String = "",
            var paydayText: String = "1",
            var customIntervalText: String = "10"
        ) : DashboardDialogDraft()

        data class TransactionDetail(
            var transactionId: Long
        ) : DashboardDialogDraft()

        data class Settings(
            var profileNameText: String = "",
            var profileNoteText: String = "",
            var profilePhotoPath: String? = null,
            var originalProfilePhotoPath: String? = null
        ) : DashboardDialogDraft()
    }

    var activeDashboardDialog: DashboardDialogDraft? = null
    var pendingOpenSetupBudget: Boolean = false

    // Menu screen state & dialog draft
    var menuSelectedCategory: String = "semua"
    var menuSearchQuery: String = ""
    var isMenuSearchVisible: Boolean = false
    var menuAffordableOnly: Boolean = true

    data class AddCustomMenuDraft(
        var nameText: String = "",
        var priceText: String = "",
        var category: String = "makan_siang",
        var isTanggalTua: Boolean = true
    )

    var activeAddCustomMenuDraft: AddCustomMenuDraft? = null

    // Target screen dialog drafts
    data class AddTargetDraft(
        var editingTargetId: Long? = null,
        var nameText: String = "",
        var amountText: String = "",
        var savedAmountText: String = "",
        var selectedTag: String = "Elektronik"
    )

    data class AddSavingDraft(
        var targetId: Long,
        var amountText: String = ""
    )

    var activeAddTargetDraft: AddTargetDraft? = null
    var activeAddSavingDraft: AddSavingDraft? = null

    // Brankas screen dialog draft
    data class EditBrankasDraft(
        var brankasText: String = "",
        var fixedCostText: String = ""
    )

    var activeEditBrankasDraft: EditBrankasDraft? = null
}
