package com.example.ui.components

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.domain.AuditLogEntry
import com.example.domain.ExpenseCategory
import com.example.domain.ExpenseType
import com.example.domain.FundContribution
import com.example.domain.JoinRequest
import com.example.domain.MemberFinancialSummary
import com.example.domain.MemberStatus
import com.example.domain.MoneyFormatter
import com.example.domain.SettlementDirection
import com.example.domain.Tour
import com.example.domain.TourCalculator
import com.example.domain.TourExpense
import com.example.domain.TourMember
import com.example.domain.UserRole
import com.example.ui.theme.LocalTourBondColors
import kotlin.math.abs

@Composable
fun CreateTourDialog(
    isSubmitting: Boolean = false,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onCreate: (name: String, destination: String, dateRange: String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var destination by remember { mutableStateOf("") }
    var dateRange by remember { mutableStateOf("১০ – ১৩ ডিসেম্বর ২০২৬") }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = {
            Text("Create Tour (নতুন ট্যুর)", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "ট্যুর তৈরি করলে আপনি Organizer হবেন এবং বন্ধুদের জন্য একটি Invite Code তৈরি হবে।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    enabled = !isSubmitting,
                    label = { Text("ট্যুরের নাম (Tour Name)") },
                    placeholder = { Text("যেমন: বান্দরবান ভ্রমণ") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_tour_name"),
                )
                OutlinedTextField(
                    value = destination,
                    onValueChange = { destination = it },
                    enabled = !isSubmitting,
                    label = { Text("গন্তব্য (Destination)") },
                    placeholder = { Text("যেমন: নীলগিরি, বান্দরবান") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_tour_destination"),
                )
                OutlinedTextField(
                    value = dateRange,
                    onValueChange = { dateRange = it },
                    enabled = !isSubmitting,
                    label = { Text("তারিখ (Dates)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_tour_dates"),
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("create_tour_error_text"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, destination, dateRange) },
                enabled = !isSubmitting && name.isNotBlank() && destination.isNotBlank(),
                modifier = Modifier.testTag("confirm_create_tour"),
            ) {
                if (isSubmitting) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
            ) { Text("Cancel") }
        },
    )
}

@Composable
fun JoinTourDialog(
    defaultMemberName: String = "",
    isOnline: Boolean = true,
    isSubmitting: Boolean = false,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onJoin: (inviteCode: String, memberName: String) -> Unit,
) {
    var code by remember { mutableStateOf("") }
    var memberName by remember(defaultMemberName) { mutableStateOf(defaultMemberName) }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = {
            Text("Join via Code", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "ট্যুরের Invite Code দিন। আপনার যোগদানের অনুরোধটি Organizer অনুমোদন করলে ট্যুরে যুক্ত হবেন।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!isOnline) {
                    Text(
                        text = "আপনি এখন অফলাইনে আছেন। Join Request পাঠাতে ইন্টারনেট সংযোগ চালু করুন।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("join_tour_offline_notice"),
                    )
                }
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    enabled = !isSubmitting,
                    label = { Text("Invite Code") },
                    placeholder = { Text("TB-XXXX-XXXX") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_invite_code"),
                )
                OutlinedTextField(
                    value = memberName,
                    onValueChange = { memberName = it },
                    enabled = !isSubmitting,
                    label = { Text("আপনার নাম (Name)") },
                    placeholder = { Text("যেমন: নাফিস করিম") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_join_member_name"),
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("join_tour_error_text"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onJoin(code, memberName) },
                enabled = !isSubmitting && code.isNotBlank() && memberName.isNotBlank(),
                modifier = Modifier.testTag("confirm_join_tour"),
            ) {
                if (isSubmitting) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text("Join Tour")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
            ) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddOrEditExpenseDialog(
    tour: Tour,
    editingExpense: TourExpense? = null,
    onDismiss: () -> Unit,
    onSubmit: (
        title: String,
        expenseType: ExpenseType,
        beneficiaryMemberId: String?,
        category: ExpenseCategory,
        amountPaisa: Long,
        timestampMillis: Long,
        note: String,
        reason: String,
    ) -> Unit,
) {
    val ext = LocalTourBondColors.current
    val now = remember { System.currentTimeMillis() }
    var expenseType by remember { mutableStateOf(editingExpense?.expenseType ?: ExpenseType.TOUR) }
    var beneficiaryMemberId by remember { mutableStateOf(editingExpense?.beneficiaryMemberId) }
    var memberDropdownExpanded by remember { mutableStateOf(false) }

    var title by remember { mutableStateOf(editingExpense?.title ?: "") }
    var amountText by remember {
        mutableStateOf(
            editingExpense?.let {
                val taka = it.amountPaisa / 100
                val rem = it.amountPaisa % 100
                if (rem == 0L) taka.toString() else "$taka.${rem.toString().padStart(2, '0')}"
            } ?: "",
        )
    }
    var category by remember { mutableStateOf(editingExpense?.category ?: ExpenseCategory.FOOD) }
    var selectedTimestamp by remember {
        mutableLongStateOf(editingExpense?.timestampMillis ?: now)
    }
    var note by remember { mutableStateOf(editingExpense?.note ?: "") }
    var editReason by remember { mutableStateOf("") }

    val parsedAmount = MoneyFormatter.parseTakaInputToPaisa(amountText)
    val activeAtSelectedTime = remember(tour.members, selectedTimestamp) {
        TourCalculator.activeMembersAt(tour.members, selectedTimestamp)
    }
    val selectablePersonalMembers = remember(tour.members) {
        tour.members.sortedBy { it.joinOrder }
    }
    val selectedBeneficiary = remember(selectablePersonalMembers, beneficiaryMemberId) {
        selectablePersonalMembers.firstOrNull { it.id == beneficiaryMemberId }
    }

    val previewShares = remember(parsedAmount, activeAtSelectedTime, expenseType, selectedBeneficiary) {
        if (parsedAmount == null || parsedAmount <= 0L) {
            emptyList()
        } else if (expenseType == ExpenseType.PERSONAL) {
            if (selectedBeneficiary != null) {
                TourCalculator.allocatePersonalExpense(parsedAmount, selectedBeneficiary.id)
            } else {
                emptyList()
            }
        } else {
            TourCalculator.splitAmountEqually(parsedAmount, activeAtSelectedTime.map { it.id })
        }
    }

    val earliestJoin = remember(tour.members) {
        tour.members.minOfOrNull { it.joinedAtMillis } ?: now
    }
    val timePresets = remember(now, earliestJoin, editingExpense) {
        buildList {
            if (editingExpense != null) {
                add("মূল সময়" to editingExpense.timestampMillis)
            }
            add("এখন (Current)" to now)
            add("ট্যুরের শুরু (+১২ ঘণ্টা)" to (earliestJoin + 12L * 3600L * 1000L))
        }.distinctBy { it.first }
    }

    val canSave = title.isNotBlank() &&
        parsedAmount != null &&
        parsedAmount > 0L &&
        (editingExpense == null || editReason.isNotBlank()) &&
        if (expenseType == ExpenseType.PERSONAL) {
            selectedBeneficiary != null
        } else {
            activeAtSelectedTime.isNotEmpty()
        }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .heightIn(max = 640.dp)
                .imePadding(),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = if (editingExpense == null) "Add Expense (Common Fund)" else "Edit Expense",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "খরচটি Common Fund থেকে পরিশোধিত হিসেবে যুক্ত হবে।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Text("Expense Type (খরচের ধরন)", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ExpenseType.entries.forEach { type ->
                        val selected = type == expenseType
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                )
                                .clickable { expenseType = type }
                                .testTag("expense_type_${type.name.lowercase()}")
                                .padding(vertical = 10.dp, horizontal = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = type.labelEn,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = type.labelBn,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (expenseType == ExpenseType.PERSONAL) {
                    ExposedDropdownMenuBox(
                        expanded = memberDropdownExpanded,
                        onExpandedChange = { memberDropdownExpanded = !memberDropdownExpanded },
                    ) {
                        OutlinedTextField(
                            value = selectedBeneficiary?.let {
                                if (it.status == MemberStatus.INACTIVE) "${it.name} (Inactive)" else it.name
                            } ?: "",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Select Member (কার জন্য খরচ)") },
                            placeholder = { Text("একজন সদস্য নির্বাচন করুন") },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = memberDropdownExpanded)
                            },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                                .testTag("personal_expense_member_dropdown"),
                        )
                        ExposedDropdownMenu(
                            expanded = memberDropdownExpanded,
                            onDismissRequest = { memberDropdownExpanded = false },
                        ) {
                            selectablePersonalMembers.forEach { member ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (member.status == MemberStatus.INACTIVE) {
                                                "${member.name} (Inactive)"
                                            } else {
                                                member.name
                                            },
                                        )
                                    },
                                    onClick = {
                                        beneficiaryMemberId = member.id
                                        memberDropdownExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("খরচের বিবরণ (Description)") },
                    placeholder = {
                        Text(
                            if (expenseType == ExpenseType.PERSONAL) {
                                "যেমন: ব্যক্তিগত জ্যাকেট / ওষুধ"
                            } else {
                                "যেমন: রাতের খাবার / রিসোর্ট বিল"
                            },
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_expense_title"),
                )

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("পরিমাণ (৳ Taka)") },
                    placeholder = { Text("যেমন: 1500 বা 1500.50") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_expense_amount"),
                )

                Text("Category", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ExpenseCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = cat == category,
                            onClick = { category = cat },
                            label = { Text(cat.labelEn) },
                        )
                    }
                }

                Text("খরচের কার্যকর সময় (Date & Time)", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    timePresets.forEach { (label, ts) ->
                        FilterChip(
                            selected = selectedTimestamp == ts,
                            onClick = { selectedTimestamp = ts },
                            label = { Text(label) },
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (expenseType == ExpenseType.PERSONAL) {
                        ext.dueContainer.copy(alpha = 0.7f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        if (expenseType == ExpenseType.PERSONAL) {
                            Text(
                                text = if (selectedBeneficiary != null) {
                                    "Personal Expense: ${selectedBeneficiary.name}"
                                } else {
                                    "সদস্য নির্বাচন করা আবশ্যক"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = ext.dueText,
                            )
                            Text(
                                text = if (selectedBeneficiary != null && parsedAmount != null && parsedAmount > 0L) {
                                    "সম্পূর্ণ ${MoneyFormatter.formatTaka(parsedAmount)} শুধু ${selectedBeneficiary.name}-এর হিসাবে যুক্ত হবে। অন্য সদস্যদের মধ্যে ভাগ হবে না।"
                                } else {
                                    "সম্পূর্ণ খরচ শুধু নির্বাচিত সদস্যের হিসাবে যুক্ত হবে (অন্যদের ওপর ভাগ হবে না) এবং Common Fund ব্যালেন্স কমবে।"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        } else {
                            Text(
                                text = "নির্বাচিত সময়ে Active সদস্য: ${MoneyFormatter.formatBengaliInt(activeAtSelectedTime.size)} জন",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = activeAtSelectedTime.joinToString(", ") { it.name }.ifEmpty { "কেউ নেই" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (previewShares.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "প্রাক্কলিত ভাগ: ${TourCalculator.formatShareRangeLabel(previewShares)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("নোট (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (editingExpense != null) {
                    OutlinedTextField(
                        value = editReason,
                        onValueChange = { editReason = it },
                        label = { Text("সংশোধনের কারণ (Audit Log-এ থাকবে)") },
                        placeholder = { Text("যেমন: প্রকৃত বিল আপডেট করা হলো") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("input_edit_reason"),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (parsedAmount != null && parsedAmount > 0L && title.isNotBlank()) {
                                onSubmit(
                                    title,
                                    expenseType,
                                    if (expenseType == ExpenseType.PERSONAL) beneficiaryMemberId else null,
                                    category,
                                    parsedAmount,
                                    selectedTimestamp,
                                    note,
                                    editReason,
                                )
                            }
                        },
                        enabled = canSave,
                        modifier = Modifier.testTag("confirm_save_expense"),
                    ) {
                        Text(if (editingExpense == null) "Save Expense" else "Update Expense")
                    }
                }
            }
        }
    }
}

@Composable
fun DeleteExpenseDialog(
    expense: TourExpense,
    onDismiss: () -> Unit,
    onConfirmDelete: (reason: String) -> Unit,
) {
    var reason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete Expense?", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "“${expense.title}” (${MoneyFormatter.formatTaka(expense.amountPaisa)}) হিসাব থেকে বাদ যাবে, তবে পূর্বের রেকর্ড সম্পূর্ণভাবে Audit History-তে সংরক্ষিত থাকবে।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("বাতিলের কারণ (Required)") },
                    placeholder = { Text("যেমন: ডুপ্লিকেট এন্ট্রি") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_delete_reason"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmDelete(reason) },
                enabled = reason.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("confirm_delete_expense"),
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun AddContributionDialog(
    tour: Tour,
    onDismiss: () -> Unit,
    onSubmit: (memberId: String, amountPaisa: Long, note: String, timestampMillis: Long) -> Unit,
) {
    val now = remember { System.currentTimeMillis() }
    val activeMembers = remember(tour.members) {
        tour.members.filter { it.status == MemberStatus.ACTIVE }.sortedBy { it.joinOrder }
    }
    var selectedMemberId by remember(activeMembers) {
        mutableStateOf(activeMembers.firstOrNull()?.id ?: "")
    }
    var amountText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var selectedTimestamp by remember { mutableLongStateOf(now) }
    val earliestJoin = remember(tour.members) {
        tour.members.minOfOrNull { it.joinedAtMillis } ?: now
    }
    val timePresets = remember(now, earliestJoin) {
        listOf(
            "এখন (Now)" to now,
            "ট্যুরের শুরু" to earliestJoin,
        ).distinctBy { it.second }
    }
    val parsedAmount = MoneyFormatter.parseTakaInputToPaisa(amountText)
    val amountInvalid = amountText.isNotBlank() && (parsedAmount == null || parsedAmount <= 0L)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .heightIn(max = 600.dp)
                .imePadding(),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Add Contribution",
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = "সদস্যের Common Fund-এ জমা দেওয়া টাকা রেকর্ড করুন। পূর্বের খরচের ভাগ এতে পরিবর্তন হবে না।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Text("সদস্য নির্বাচন করুন (Select Member)", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    activeMembers.forEach { member ->
                        FilterChip(
                            selected = member.id == selectedMemberId,
                            onClick = { selectedMemberId = member.id },
                            label = { Text(member.name) },
                        )
                    }
                }

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("জমার পরিমাণ (৳ Taka)") },
                    placeholder = { Text("যেমন: 2000") },
                    isError = amountInvalid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_contribution_amount"),
                )
                if (amountInvalid) {
                    Text(
                        text = "সঠিক ধনাত্মক পরিমাণ লিখুন।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                if (timePresets.size > 1) {
                    Text("জমার সময় (Date & Time)", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        timePresets.forEach { (label, ts) ->
                            FilterChip(
                                selected = selectedTimestamp == ts,
                                onClick = { selectedTimestamp = ts },
                                label = { Text(label) },
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("মাধ্যম / নোট") },
                    placeholder = { Text("যেমন: bKash / নগদ") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_contribution_note"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (parsedAmount != null && parsedAmount > 0L && selectedMemberId.isNotEmpty()) {
                                onSubmit(selectedMemberId, parsedAmount, note, selectedTimestamp)
                            }
                        },
                        enabled = selectedMemberId.isNotEmpty() && parsedAmount != null && parsedAmount > 0L,
                        modifier = Modifier.testTag("confirm_save_contribution"),
                    ) {
                        Text("Save Contribution")
                    }
                }
            }
        }
    }
}

@Composable
fun ContributionDetailDialog(
    tour: Tour,
    contribution: FundContribution,
    onDismiss: () -> Unit,
) {
    val ext = LocalTourBondColors.current
    val memberName = remember(tour.members, contribution.memberId) {
        tour.members.firstOrNull { it.id == contribution.memberId }?.name ?: "সদস্য"
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .heightIn(max = 560.dp),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Common Fund জমা",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = "$memberName • ${MoneyFormatter.formatDateTime(contribution.timestampMillis)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    StatusPill(
                        text = MoneyFormatter.formatTaka(contribution.amountPaisa, showPlusSign = true),
                        containerColor = ext.refundContainer,
                        contentColor = ext.refundText,
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

                Text(
                    text = "রেকর্ড করেছেন: ${contribution.recordedBy}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (contribution.note.isNotBlank()) {
                    Text(
                        text = "মাধ্যম / নোট: ${contribution.note}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "অডিট ও নিরাপত্তা নীতির কারণে নিশ্চিতকৃত Common Fund জমার এন্ট্রি অপরিবর্তনীয় (Immutable Ledger)। অতিরিক্ত জমা হলে নতুন Add Contribution যোগ করুন; অতিরিক্ত লেখা হয়ে থাকলে চূড়ান্ত Settlement-এ সমন্বয় করুন।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp),
                    )
                }

                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
}

@Composable
fun TransactionDetailDialog(
    tour: Tour,
    expense: TourExpense,
    currentUserRole: UserRole,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val ext = LocalTourBondColors.current
    val memberMap = remember(tour.members) { tour.members.associateBy { it.id } }
    val itemLogs: List<AuditLogEntry> = remember(tour.auditLogs, expense.id) {
        tour.auditLogs.filter { it.targetId == expense.id }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .heightIn(max = 580.dp),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = expense.title,
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = "${expense.category.labelEn} (${expense.category.labelBn}) • ${MoneyFormatter.formatDateTime(expense.timestampMillis)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    StatusPill(
                        text = MoneyFormatter.formatTaka(expense.amountPaisa),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.primary,
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusPill(
                        text = expense.expenseType.labelEn,
                        containerColor = if (expense.expenseType == ExpenseType.PERSONAL) {
                            ext.dueContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        contentColor = if (expense.expenseType == ExpenseType.PERSONAL) {
                            ext.dueText
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                    if (expense.isEdited) {
                        StatusPill(
                            text = "Edited",
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (expense.note.isNotBlank()) {
                    Text(
                        text = "নোট: ${expense.note}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

                if (expense.expenseType == ExpenseType.PERSONAL) {
                    val beneficiaryName = memberMap[expense.beneficiaryMemberId]?.name ?: "সদস্য"
                    Text(
                        text = "ব্যক্তিগত খরচ বরাদ্দ (Personal Allocation)",
                        style = MaterialTheme.typography.titleSmall,
                        color = ext.dueText,
                    )
                    Text(
                        text = "Common Fund থেকে পরিশোধিত এবং ১০০% বরাদ্দ হয়েছে:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(beneficiaryName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = MoneyFormatter.formatTaka(expense.amountPaisa),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = ext.dueText,
                        )
                    }
                } else {
                    Text(
                        text = "খরচের সময়ে Active সদস্যদের ভাগ (${MoneyFormatter.formatBengaliInt(expense.participantShares.size)} জন)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )

                    expense.participantShares.forEach { share ->
                        val name = memberMap[share.memberId]?.name ?: "সদস্য"
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(name, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = MoneyFormatter.formatTaka(share.sharePaisa),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                if (itemLogs.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    Text(
                        text = "Audit History (এই খরচের পরিবর্তনের ইতিহাস)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    itemLogs.forEach { log ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "${log.actionType.labelEn} • ${MoneyFormatter.formatDateTime(log.timestampMillis)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.dueText,
                                )
                                Text(log.summaryBn, style = MaterialTheme.typography.bodySmall)
                                if (log.beforeValue != null || log.afterValue != null) {
                                    Text(
                                        text = "আগে: ${log.beforeValue ?: "-"} → পরে: ${log.afterValue ?: "-"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (!log.reason.isNullOrBlank()) {
                                    Text(
                                        text = "কারণ: ${log.reason} (${log.actorName})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (currentUserRole == UserRole.ORGANIZER && !expense.isDeleted) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = onEdit,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("detail_edit_expense"),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Edit")
                            }
                            OutlinedButton(
                                onClick = onDelete,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("detail_delete_expense"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Delete")
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
}

@Composable
fun AddMemberDialog(
    tour: Tour,
    onDismiss: () -> Unit,
    onAdd: (name: String, effectiveJoinedAtMillis: Long) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    val now = remember { System.currentTimeMillis() }
    val earliest = remember(tour.members) { tour.members.minOfOrNull { it.joinedAtMillis } ?: now }
    var useNow by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Member", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "নতুন সদস্যের কার্যকর সময় থেকে পরবর্তী খরচগুলোতে তার ভাগ হিসাব হবে। পূর্বের খরচ অপরিবর্তিত থাকবে।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("সদস্যের নাম (Member Name)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_add_member_name"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = useNow,
                        onClick = { useNow = true },
                        label = { Text("এখন থেকে (Now)") },
                    )
                    FilterChip(
                        selected = !useNow,
                        onClick = { useNow = false },
                        label = { Text("ট্যুরের শুরু থেকে") },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(name, if (useNow) now else earliest) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("confirm_add_member"),
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun DeactivateMemberDialog(
    member: TourMember,
    onDismiss: () -> Unit,
    onConfirm: (effectiveDeactivatedAtMillis: Long, reason: String) -> Unit,
) {
    var reason by remember { mutableStateOf("") }
    val now = remember { System.currentTimeMillis() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Deactivate Member?", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${member.name}-কে Inactive করা হলে তিনি মুছে যাবেন না। নিষ্ক্রিয় হওয়ার আগ পর্যন্ত সব খরচে তার ভাগ থাকবে; এরপরের নতুন খরচে আর ভাগ পড়বে না।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "কার্যকর সময়: ${MoneyFormatter.formatDateTime(now)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("কারণ (Optional)") },
                    placeholder = { Text("যেমন: আগেই ফিরে যাচ্ছেন") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(now, reason) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("confirm_deactivate_member"),
            ) {
                Text("Deactivate")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun ReactivateMemberDialog(
    member: TourMember,
    onDismiss: () -> Unit,
    onConfirm: (newDisplayName: String, effectiveJoinedAtMillis: Long, reason: String) -> Unit,
) {
    val now = remember { System.currentTimeMillis() }
    val minTimestamp = remember(member) { member.deactivatedAtMillis ?: member.joinedAtMillis }
    val effectiveTime = remember(now, minTimestamp) { maxOf(now, minTimestamp) }
    var displayName by remember(member) { mutableStateOf("${member.name} (পুনঃযোগদান)") }
    var reason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rejoin Tour Member?", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "নিরাপত্তা ও অডিট নীতির কারণে ${member.name}-এর পূর্বের নিষ্ক্রিয় রেকর্ড অপরিবর্তিত থাকবে। Rejoin করলে বর্তমান সময় থেকে একটি নতুন Active সদস্যপদ যুক্ত হবে এবং শুধু পরবর্তী খরচগুলোতে ভাগ পড়বে।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!member.uid.isNullOrBlank()) {
                    Text(
                        text = "বিঃদ্রঃ এই সদস্যের Google অ্যাকাউন্ট ইতিমধ্যে ট্যুরে যুক্ত রয়েছে; নতুন সক্রিয় পর্বটি ম্যানুয়াল সদস্য হিসেবে হিসাব রাখবে।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = "নতুন কার্যকর সময়: ${MoneyFormatter.formatDateTime(effectiveTime)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("নতুন পর্বের নাম (Display Name)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_reactivate_name"),
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("কারণ (Optional)") },
                    placeholder = { Text("যেমন: দ্বিতীয় দিনে পুনরায় যোগ দিয়েছেন") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_reactivate_reason"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(displayName, effectiveTime, reason) },
                enabled = displayName.isNotBlank(),
                modifier = Modifier.testTag("confirm_reactivate_member"),
            ) {
                Text("Rejoin Member")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun ApproveJoinRequestDialog(
    tour: Tour,
    request: JoinRequest,
    onDismiss: () -> Unit,
    onApproveNewMember: (effectiveJoinedAtMillis: Long) -> Unit,
    onLinkExistingMember: (memberId: String) -> Unit,
) {
    val unlinkedManualMembers = remember(tour.members) {
        tour.members
            .filter { it.uid.isNullOrBlank() && it.role != UserRole.ORGANIZER }
            .sortedBy { it.joinOrder }
    }
    var linkToExisting by remember(unlinkedManualMembers) { mutableStateOf(false) }
    var selectedManualMemberId by remember(unlinkedManualMembers) {
        mutableStateOf(unlinkedManualMembers.firstOrNull()?.id.orEmpty())
    }
    val now = remember { System.currentTimeMillis() }
    val earliest = remember(tour.members) { tour.members.minOfOrNull { it.joinedAtMillis } ?: now }
    var useNow by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Approve Join Request", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${request.name} ট্যুরে যোগ দিতে চান।",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (!request.email.isNullOrBlank()) {
                    Text(
                        text = request.email,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (unlinkedManualMembers.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !linkToExisting,
                            onClick = { linkToExisting = false },
                            label = { Text("নতুন সদস্য") },
                        )
                        FilterChip(
                            selected = linkToExisting,
                            onClick = { linkToExisting = true },
                            label = { Text("অফলাইন সদস্য লিংক") },
                            modifier = Modifier.testTag("toggle_link_manual_member"),
                        )
                    }
                }

                if (linkToExisting && unlinkedManualMembers.isNotEmpty()) {
                    Text(
                        text = "পূর্বের কোন অফলাইন সদস্যের সাথে এই Google অ্যাকাউন্ট যুক্ত করবেন?",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        unlinkedManualMembers.forEach { member ->
                            FilterChip(
                                selected = member.id == selectedManualMemberId,
                                onClick = { selectedManualMemberId = member.id },
                                label = { Text(member.name) },
                                modifier = Modifier.testTag("link_candidate_${member.id}"),
                            )
                        }
                    }
                    Text(
                        text = "লিংক করলে ঐ সদস্যের আগের সকল জমা ও খরচের ভাগ অপরিবর্তিত থাকবে।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Text(
                        text = "কার্যকর যোগদানের সময় নির্বাচন করুন (আগের খরচের ভাগ পড়বে না):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = useNow,
                            onClick = { useNow = true },
                            label = { Text("এখন থেকে (Now)") },
                        )
                        FilterChip(
                            selected = !useNow,
                            onClick = { useNow = false },
                            label = { Text("ট্যুরের শুরু থেকে") },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (linkToExisting && selectedManualMemberId.isNotBlank()) {
                        onLinkExistingMember(selectedManualMemberId)
                    } else {
                        onApproveNewMember(if (useNow) now else earliest)
                    }
                },
                enabled = !linkToExisting || selectedManualMemberId.isNotBlank(),
                modifier = Modifier.testTag("confirm_approve_join_dialog"),
            ) {
                Text(if (linkToExisting) "Link & Approve" else "Approve Member")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun MarkSettledDialog(
    summary: MemberFinancialSummary,
    onDismiss: () -> Unit,
    onConfirm: (direction: SettlementDirection, amountPaisa: Long, note: String) -> Unit,
) {
    val remaining = summary.remainingToSettlePaisa
    val direction = if (remaining >= 0L) {
        SettlementDirection.REFUND_FROM_FUND
    } else {
        SettlementDirection.COLLECT_TO_FUND
    }
    val defaultAbs = abs(remaining)
    var amountText by remember(defaultAbs) {
        val taka = defaultAbs / 100
        val rem = defaultAbs % 100
        mutableStateOf(if (rem == 0L) taka.toString() else "$taka.${rem.toString().padStart(2, '0')}")
    }
    var note by remember { mutableStateOf("") }
    val parsedAmount = MoneyFormatter.parseTakaInputToPaisa(amountText)
    val exceedsRemaining = parsedAmount != null && parsedAmount > defaultAbs
    val isValidAmount = parsedAmount != null && parsedAmount in 1L..defaultAbs

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Confirm Settlement", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (direction == SettlementDirection.REFUND_FROM_FUND) {
                        "${summary.member.name}-কে Common Fund থেকে রিফান্ড প্রদান নিশ্চিত করুন।"
                    } else {
                        "${summary.member.name}-এর কাছ থেকে বকেয়া টাকা Common Fund-এ গ্রহণ নিশ্চিত করুন।"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "হিসাব অনুযায়ী বাকি: ${MoneyFormatter.formatTaka(defaultAbs)} (আংশিক পরিশোধও রেকর্ড করা যাবে)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("পরিশোধিত পরিমাণ (৳ Taka)") },
                    isError = exceedsRemaining,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_settled_amount"),
                )
                if (exceedsRemaining) {
                    Text(
                        text = "অবশিষ্ট ${MoneyFormatter.formatTaka(defaultAbs)}-এর বেশি পরিশোধ রেকর্ড করা যাবে না।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("পরিশোধের মাধ্যম / নোট") },
                    placeholder = { Text("যেমন: bKash / নগদ বুঝিয়ে দেওয়া হলো") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_settled_note"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (parsedAmount != null && isValidAmount) {
                        onConfirm(direction, parsedAmount, note)
                    }
                },
                enabled = isValidAmount,
                modifier = Modifier.testTag("confirm_mark_settled"),
            ) {
                Text("Mark as Settled")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun TourSettingsDialog(
    tour: Tour,
    currentUserRole: UserRole,
    isOnline: Boolean,
    pendingSyncCount: Int,
    onDismiss: () -> Unit,
    onToggleCompleted: () -> Unit,
    onCopyMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val shareMessage = "TourBond-এ “${tour.name}” ট্যুরে যোগ দিন!\nInvite Code: ${tour.inviteCode}\nলিংক: tourbond://join/${tour.inviteCode}"

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .heightIn(max = 580.dp),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TourBondBrandLogo(
                    compact = true,
                    showTagline = true,
                )
                Text(
                    text = "Tour Settings & Invite",
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = "${tour.name} • ${tour.destination}\n${tour.dateRangeLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("Invite Code", style = MaterialTheme.typography.labelSmall)
                            Text(
                                text = tour.inviteCode,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(tour.inviteCode))
                                    onCopyMessage("Invite Code (${tour.inviteCode}) কপি হয়েছে")
                                },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(16.dp))
                            }
                            Button(
                                onClick = {
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        putExtra(Intent.EXTRA_TEXT, shareMessage)
                                        type = "text/plain"
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Share TourBond Invite"))
                                },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Share")
                            }
                        }
                    }
                }

                if (currentUserRole == UserRole.ORGANIZER) {
                    OutlinedButton(
                        onClick = {
                            onToggleCompleted()
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("settings_toggle_completed_button"),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(
                            text = if (tour.isCompleted) "Reopen Tour (Active করুন)" else "Mark Tour as Completed",
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val syncStatusBn = when {
                        !isOnline -> "অফলাইন মোড • পরিবর্তন লোকালি সংরক্ষিত হবে"
                        pendingSyncCount > 0 -> "${MoneyFormatter.formatBengaliInt(pendingSyncCount)} টি পরিবর্তন সিঙ্ক হচ্ছে"
                        else -> "সকল তথ্য ক্লাউডে সিঙ্ক সম্পন্ন ✓"
                    }
                    Text(
                        text = "আপনার ভূমিকা: ${currentUserRole.labelEn} • $syncStatusBn",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp),
                    )
                }

                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    TextButton(onClick = onDismiss) { Text("Close") }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                        .testTag("settings_branding_row"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(id = R.string.branding_watermark),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        letterSpacing = 0.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}
