package com.synthesis.ui.screens

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import com.synthesis.ui.i18n.trNow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.synthesis.data.local.entity.SynthesizedResearchEntity
import com.synthesis.data.local.entity.researchSourceIdentityReview
import com.synthesis.data.local.entity.buildResearchClipboardSummary
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.SynthesizedResearchViewModel
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SynthesizedResearchScreen(
    onNavigateBack: () -> Unit,
    viewModel: SynthesizedResearchViewModel = hiltViewModel()
) {
    val archiveRequest by viewModel.archiveRequest.collectAsState()
    val archiveResult by viewModel.archiveResult.collectAsState()
    val archiveCount by viewModel.archiveCount.collectAsState()
    val result = archiveResult.takeIf { it.request == archiveRequest }
    val page = result?.page
    val researchList = page?.rows.orEmpty()
    val searchQuery = archiveRequest.query
    val selectedCategory = archiveRequest.category
    val bookmarkedOnly = archiveRequest.bookmarkedOnly

    var showAddDialog by remember { mutableStateOf(false) }
    var itemToDelete by remember { mutableStateOf<SynthesizedResearchEntity?>(null) }
    var selectedEntityDetails by remember { mutableStateOf<SynthesizedResearchEntity?>(null) }
    val context = LocalContext.current

    // SYN-330: Display persistence feedback only after asynchronous Room DAO completion
    LaunchedEffect(viewModel) {
        viewModel.persistenceEvents.collect { event ->
            val msg = when (event) {
                is SynthesizedResearchViewModel.ResearchPersistenceEvent.Saved -> "Sinteză salvată în Room DB!"
                is SynthesizedResearchViewModel.ResearchPersistenceEvent.Deleted -> "Sinteză ștearsă din Room"
                is SynthesizedResearchViewModel.ResearchPersistenceEvent.Error -> event.message
            }
            Toast.makeText(context, trNow(msg), Toast.LENGTH_SHORT).show()
        }
    }

    val categories = listOf("EXOPLANET", "SPECTROSCOPY", "MICROLENSING", "ASTEROSEISMOLOGY", "TIDAL_OCEAN")

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "ARHIVĂ CERCETĂRI",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                color = AccentCyan.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    "ROOM DB",
                                    color = AccentCyan,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            "${archiveCount ?: "…"} rapoarte sintetizate offline",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Back"), tint = TextPrimary)
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showAddDialog = true },
                        modifier = Modifier.testTag("add_research_button")
                    ) {
                        Icon(Icons.Default.AddCircle, contentDescription = tr("Adaugă sinteză"), tint = AccentGreen)
                    }
                    IconButton(
                        onClick = {
                            viewModel.seedInitialResearch()
                            Toast.makeText(context, trNow("Arhivă curățată și actualizată!"), Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.testTag("refresh_seed_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = tr("Curăță și actualizează arhiva"), tint = AccentCyan)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = AccentCyan,
                contentColor = Color.Black,
                icon = { Icon(Icons.Default.NoteAdd, contentDescription = null) },
                text = { Text("SINTEZĂ NOUĂ", fontWeight = FontWeight.Bold) },
                modifier = Modifier.testTag("fab_add_research")
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground)
                .padding(padding)
        ) {
            // Search Input
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.onSearchQueryChanged(it) },
                placeholder = { Text("Caută după țintă, titlu sau rezumat...", color = TextSecondary) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = AccentCyan) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onSearchQueryChanged("") }) {
                            Icon(Icons.Default.Clear, contentDescription = tr("Clear"), tint = TextSecondary)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AccentCyan,
                    unfocusedBorderColor = DarkBorder,
                    focusedContainerColor = DarkSurface,
                    unfocusedContainerColor = DarkSurface,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("search_field")
            )

            // Category Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Bookmarked only chip
                FilterChip(
                    selected = bookmarkedOnly,
                    onClick = { viewModel.onToggleBookmarkFilter() },
                    modifier = Modifier.testTag("research_favorites"),
                    label = { Text("Favorite ⭐") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentAmber.copy(alpha = 0.25f),
                        selectedLabelColor = AccentAmber,
                        containerColor = DarkSurface,
                        labelColor = TextSecondary
                    ),
                    border = BorderStroke(1.dp, if (bookmarkedOnly) AccentAmber else DarkBorder)
                )

                // All chip
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { viewModel.onCategorySelected(null) },
                    label = { Text("Toate") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentCyan.copy(alpha = 0.25f),
                        selectedLabelColor = AccentCyan,
                        containerColor = DarkSurface,
                        labelColor = TextSecondary
                    ),
                    border = BorderStroke(1.dp, if (selectedCategory == null) AccentCyan else DarkBorder)
                )

                categories.forEach { category ->
                    val isSelected = selectedCategory.equals(category, ignoreCase = true)
                    FilterChip(
                        selected = isSelected,
                        onClick = { viewModel.onCategorySelected(category) },
                        label = { Text(category) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentCyan.copy(alpha = 0.25f),
                            selectedLabelColor = AccentCyan,
                            containerColor = DarkSurface,
                            labelColor = TextSecondary
                        ),
                        border = BorderStroke(1.dp, if (isSelected) AccentCyan else DarkBorder)
                    )
                }
            }

            // Results count and Database status bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${page?.totalMatches ?: "…"} rezultate găsite",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(AccentGreen)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        "Persistență Locală Activă",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentGreen
                    )
                }
            }

            // The currently displayed page, never the entire JSON archive.
            if (page == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (result?.failed == true) {
                        Button(onClick = viewModel::retryArchive) { Text("Reîncearcă încărcarea arhivei") }
                    } else {
                        CircularProgressIndicator()
                    }
                }
            } else if (researchList.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.SearchOff,
                            contentDescription = null,
                            tint = TextSecondary.copy(alpha = 0.5f),
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            "Nicio cercetare salvată conform filtrelor",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Poți reseta filtrele sau poți adăuga o nouă sinteză astronomică.",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(
                            onClick = viewModel::resetFilters,
                            colors = ButtonDefaults.buttonColors(containerColor = DarkSurface),
                            modifier = Modifier.testTag("research_reset_filters")
                        ) {
                            Text("Resetează Filtrele", color = AccentCyan)
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 80.dp)
                ) {
                    if (page.hasPrevious || page.hasNext) item {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = { viewModel.goToPage(page.index - 1) }, enabled = page.hasPrevious,
                                modifier = Modifier.testTag("research_page_previous")) { Text("‹") }
                            val start = page.index * page.size + 1
                            Text("$start–${start + researchList.size - 1} / ${page.totalMatches}", color = TextSecondary)
                            TextButton(onClick = { viewModel.goToPage(page.index + 1) }, enabled = page.hasNext,
                                modifier = Modifier.testTag("research_page_next")) { Text("›") }
                        }
                    }
                    items(researchList, key = { it.id }) { item ->
                        SynthesizedResearchCard(
                            entity = item,
                            onToggleBookmark = { viewModel.toggleBookmark(item.id) },
                            onDelete = { itemToDelete = item },
                            onClick = { selectedEntityDetails = item }
                        )
                    }
                }
            }
        }
    }

    // Detail Modal Dialog
    selectedEntityDetails?.let { entity ->
        SynthesizedDetailDialog(
            entity = entity,
            onDismiss = { selectedEntityDetails = null }
        )
    }

    // Add New Synthesis Dialog
    if (showAddDialog) {
        AddSynthesizedResearchDialog(
            onDismiss = { showAddDialog = false },
            onSave = { title, target, category, summary, dataJson, conf, sources, notes ->
                viewModel.saveSynthesizedResearch(
                    title = title,
                    targetName = target,
                    researchCategory = category,
                    summary = summary,
                    synthesizedDataJson = dataJson,
                    confidenceScore = conf,
                    sourceCount = sources,
                    observerNotes = notes
                )
                showAddDialog = false
            }
        )
    }

    // Delete Confirmation Dialog
    itemToDelete?.let { entity ->
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            containerColor = DarkSurface,
            title = { Text("Șterge Raport", color = TextPrimary) },
            text = { Text("Sigur doriți să ștergeți sinteza '${entity.title}' din baza de date?", color = TextSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteResearch(entity.id)
                        itemToDelete = null
                    }
                ) {
                    Text("Șterge", color = AccentRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) {
                    Text("Anulează", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
fun SynthesizedResearchCard(
    entity: SynthesizedResearchEntity,
    onToggleBookmark: () -> Unit,
    onDelete: () -> Unit,
    onClick: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()) }
    val formattedDate = remember(entity.timestamp) { dateFormat.format(Date(entity.timestamp)) }
    var expandedJson by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val identityReview = remember(entity) { researchSourceIdentityReview(entity) }
    val effectivelyVerified = entity.isVerified && identityReview == null

    val categoryColor = when (entity.researchCategory.uppercase()) {
        "SPECTROSCOPY" -> AccentMagenta
        "EXOPLANET" -> AccentCyan
        "MICROLENSING" -> AccentAmber
        "ASTEROSEISMOLOGY" -> AccentGreen
        "TIDAL_OCEAN" -> Color(0xFF38BDF8)
        else -> AccentPurple
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .testTag("research_card_${entity.id}"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (entity.isBookmarked) AccentAmber.copy(alpha = 0.5f) else DarkBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header: Category Badge + Target + Bookmark
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = categoryColor.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = entity.researchCategory,
                            color = categoryColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = identityReview?.displayTarget ?: entity.targetName,
                        color = AccentCyan,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onToggleBookmark) {
                        Icon(
                            imageVector = if (entity.isBookmarked) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = tr("Bookmark"),
                            tint = if (entity.isBookmarked) AccentAmber else TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = tr("Delete"),
                            tint = TextSecondary.copy(alpha = 0.7f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (identityReview != null) {
                Text("Original record title and summary are metadata, not verified source identity.",
                    style = MaterialTheme.typography.bodySmall, color = AccentAmber)
            }
            // Title
            Text(
                text = entity.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )

            Spacer(modifier = Modifier.height(6.dp))

            identityReview?.let { review ->
                Text("Recorded source identity is unverified; the original target label is not a measured catalog identity.",
                    style = MaterialTheme.typography.bodySmall, color = AccentAmber,
                    modifier = Modifier.testTag("research_source_identity_${entity.id}"))
                if (review.legacy && review.recordedTargetLabel.isNotBlank()) {
                    Text("Recorded historical target label", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    androidx.compose.material3.Text(review.recordedTargetLabel, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
            }
            // Summary (original historical note; source identity warning above is presentation only).
            Text(
                text = entity.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                lineHeight = 20.sp,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Metrics Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DarkBackground.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    // SYN-238 & SYN-466: Separate validated statistical confidence from unverified subjective scores
                    val isBatchRecord = entity.researchCategory.equals("MAST_BATCH", ignoreCase = true)
                    val confidenceTitle = when {
                        identityReview != null -> "UNVERIFIED SOURCE IDENTITY"
                        isBatchRecord -> "SCOR BATCH"
                        effectivelyVerified -> "SCOR VALIDAT"
                        else -> "EVALUARE SUBIECTIVĂ"
                    }
                    val confidenceLabel = when {
                        identityReview != null -> "N/A"
                        isBatchRecord -> "N/A (Batch)"
                        entity.confidenceScore.isFinite() && entity.confidenceScore > 0f && entity.confidenceScore <= 1f -> "${(entity.confidenceScore * 100).toInt()}%"
                        else -> "Necunoscut (Necalibrat)"
                    }
                    val confidenceColor = when {
                        isBatchRecord || entity.confidenceScore <= 0f || entity.confidenceScore > 1f || !entity.confidenceScore.isFinite() -> TextSecondary
                        identityReview != null -> AccentAmber
                        effectivelyVerified && entity.confidenceScore >= 0.9f -> AccentGreen
                        else -> AccentAmber
                    }
                    Text(confidenceTitle, fontSize = 10.sp, color = TextSecondary, fontWeight = FontWeight.Bold)
                    Text(
                        text = confidenceLabel,
                        color = confidenceColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Column {
                    Text("SURSE DOCUMENTATE", fontSize = 10.sp, color = TextSecondary, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (entity.sourceCount > 0) "${entity.sourceCount} surse" else "0 (fără surse)",
                        color = if (entity.sourceCount > 0) AccentCyan else TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("SALVAT LA", fontSize = 10.sp, color = TextSecondary, fontWeight = FontWeight.Bold)
                    Text(
                        text = formattedDate,
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            // Notes if any
            if (entity.observerNotes.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AccentCyan.copy(alpha = 0.08f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = entity.observerNotes,
                        fontSize = 11.sp,
                        color = AccentCyan,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Actions: Expand JSON or Copy
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { expandedJson = !expandedJson },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = if (expandedJson) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (expandedJson) "Ascunde date JSON" else "Examină date JSON", fontSize = 12.sp, color = AccentCyan)
                }

                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(buildResearchClipboardSummary(entity)))
                        Toast.makeText(context, trNow("Rezumat copiat în clipboard!"), Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = tr("Copiază"), tint = TextSecondary, modifier = Modifier.size(18.dp))
                }
            }

            AnimatedVisibility(visible = expandedJson) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = entity.synthesizedDataJson,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = AccentGreen,
                        lineHeight = 16.sp
                    )
                }
            }
        }
    }
}

@Composable
fun SynthesizedDetailDialog(
    entity: SynthesizedResearchEntity,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val identityReview = remember(entity) { researchSourceIdentityReview(entity) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = {
            Column {
                Text(
                    text = identityReview?.displayTarget ?: entity.targetName,
                    color = AccentCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                if (identityReview != null) Text("Original record title and summary are metadata, not verified source identity.",
                    color = AccentAmber, style = MaterialTheme.typography.bodySmall)
                Text(
                    text = entity.title,
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                identityReview?.let { review ->
                    Text("Recorded source identity is unverified; the original target label is not a measured catalog identity.",
                        color = AccentAmber, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("research_source_identity_detail"))
                    if (review.legacy && review.recordedTargetLabel.isNotBlank()) {
                        Text("Recorded historical target label", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                        androidx.compose.material3.Text(review.recordedTargetLabel, color = TextSecondary)
                    }
                    if (entity.isVerified) Text("Original record had a verification flag; this does not verify its source identity.",
                        color = AccentAmber, style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    text = entity.summary,
                    color = TextSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )

                if (entity.observerNotes.isNotBlank()) {
                    Surface(
                        color = AccentAmber.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Notă observator: ${entity.observerNotes}",
                            color = AccentAmber,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }

                Text("Date Tehnice Sintetizate:", fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 13.sp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black, RoundedCornerShape(6.dp))
                        .padding(8.dp)
                ) {
                    Text(
                        text = entity.synthesizedDataJson,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = AccentGreen
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val exportPayload = buildStructuredResearchExport(entity)
                    clipboard.setText(AnnotatedString(exportPayload))
                    Toast.makeText(context, trNow("Raport structurat copiat!"), Toast.LENGTH_SHORT).show()
                }
            ) {
                Text("Copiază Raport", color = AccentCyan)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Închide", color = TextSecondary)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSynthesizedResearchDialog(
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        target: String,
        category: String,
        summary: String,
        dataJson: String,
        confidence: Float,
        sourceCount: Int,
        notes: String
    ) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("EXOPLANET") }
    var summary by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var referencesText by remember { mutableStateOf("") }
    // SYN-466: Default manual confidence is unassessed (0f = unknown), never prefilled at 0.92f
    var includeSubjectiveScore by remember { mutableStateOf(false) }
    var subjectiveScore by remember { mutableFloatStateOf(0.50f) }

    val categories = listOf("EXOPLANET", "SPECTROSCOPY", "MICROLENSING", "ASTEROSEISMOLOGY", "TIDAL_OCEAN")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = { Text("Adaugă Sinteză Manuală (Neverificată)", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it },
                    label = { Text("Nume Țintă (ex. TOI-1233 b)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Titlu Raport") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Category selection row
                Text("Categorie:", fontSize = 12.sp, color = TextSecondary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat, fontSize = 11.sp) }
                        )
                    }
                }

                OutlinedTextField(
                    value = summary,
                    onValueChange = { summary = it },
                    label = { Text("Rezumat Sinteză Științifică") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = referencesText,
                    onValueChange = { referencesText = it },
                    label = { Text("Referințe / Surse documentate (separate prin virgulă)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Note Observator (opțional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        if (includeSubjectiveScore) "Evaluare subiectivă (nevalidată): ${(subjectiveScore * 100).toInt()}%"
                        else "Scor încredere: Necunoscut (implicit)",
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        fontSize = 12.sp,
                        color = if (includeSubjectiveScore) AccentAmber else TextSecondary
                    )
                    Switch(
                        checked = includeSubjectiveScore,
                        onCheckedChange = { includeSubjectiveScore = it }
                    )
                }
                if (includeSubjectiveScore) {
                    Slider(
                        value = subjectiveScore,
                        onValueChange = { subjectiveScore = it },
                        valueRange = 0.0f..1.0f,
                        colors = SliderDefaults.colors(thumbColor = AccentAmber, activeTrackColor = AccentAmber)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank() && target.isNotBlank()) {
                        val parsedSources = referencesText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                        val effectiveConfidence = if (includeSubjectiveScore) subjectiveScore else 0f
                        val researchJson = buildManualResearchPayloadJson(
                            target = target,
                            category = category,
                            subjectiveConfidence = if (includeSubjectiveScore) subjectiveScore.toDouble() else null,
                            documentedSources = parsedSources,
                            observerNotes = notes
                        )
                        onSave(title, target, category, summary, researchJson, effectiveConfidence, parsedSources.size, notes)
                    }
                },
                enabled = title.isNotBlank() && target.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black)
            ) {
                Text("Salvează în Room", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Anulează", color = TextSecondary)
            }
        }
    )
}

/**
 * SYN-465, SYN-466, SYN-467: Builds an honest JSON payload for manually authored research notes
 * that never emits SYNTHESIZED_VERIFIED, never invents a 0.92 confidence score, and derives
 * sources_count strictly from documented references.
 */
internal fun buildManualResearchPayloadJson(
    target: String,
    category: String,
    subjectiveConfidence: Double?,
    documentedSources: List<String>,
    observerNotes: String,
    timestampMs: Long = System.currentTimeMillis()
): String {
    val cleanSources = documentedSources.map { it.trim() }.filter { it.isNotEmpty() }
    return org.json.JSONObject().apply {
        put("schema_version", "1.1")
        put("target", target.trim())
        put("category", category.trim())
        put("provenance", "MANUAL_USER_ENTRY")
        put("verification_status", "UNVERIFIED_MANUAL_NOTE")
        put("is_verified", false)
        if (subjectiveConfidence != null && subjectiveConfidence.isFinite() && subjectiveConfidence in 0.0..1.0) {
            put("subjective_confidence_unvalidated", subjectiveConfidence)
        } else {
            put("subjective_confidence_unvalidated", org.json.JSONObject.NULL)
        }
        put("sources_count", cleanSources.size)
        put("documented_sources", org.json.JSONArray(cleanSources))
        put("observer_notes", observerNotes)
        put("timestamp_ms", timestampMs)
    }.toString()
}

/**
 * SYN-465 & SYN-469: Builds a single structured export envelope whose verification status,
 * source count, saved UTC timestamp, and confidence provenance are derived strictly from the
 * Room entity so raw payload JSON can never contradict entity metadata.
 */
internal fun buildStructuredResearchExport(entity: SynthesizedResearchEntity): String {
    val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    val savedAtUtc = isoFormat.format(Date(entity.timestamp))
    val isBatchRecord = entity.researchCategory.equals("MAST_BATCH", ignoreCase = true)
    val identityReview = researchSourceIdentityReview(entity)
    val effectivelyVerified = entity.isVerified && identityReview == null
    val verificationStatus = if (effectivelyVerified) "VERIFIED_BY_PIPELINE" else "UNVERIFIED"
    val sanitizedPayload: Any = runCatching {
        val obj = org.json.JSONObject(entity.synthesizedDataJson)
        // Strip any conflicting legacy verified claim when entity itself is unverified
        if (!effectivelyVerified) {
            obj.remove("status")
            obj.put("verification_status", verificationStatus)
            obj.put("is_verified", false)
        }
        obj
    }.getOrElse { entity.synthesizedDataJson }

    return org.json.JSONObject().apply {
        put("schema_version", "1.1")
        put("exporter_build", org.json.JSONObject().apply {
            com.synthesis.AppBuildIdentity.current.fields().forEach { (key,value) -> put(key,value ?: org.json.JSONObject.NULL) }
        })
        put("id", entity.id)
        put("title", entity.title)
        put("target_name", if (identityReview == null) entity.targetName else org.json.JSONObject.NULL)
        put("research_category", entity.researchCategory)
        put("is_verified", effectivelyVerified)
        identityReview?.let { review ->
            put("source_identity_status", review.sourceIdentityStatus)
            if (review.legacy) put("legacy_recorded_target_label", review.recordedTargetLabel)
            review.intendedFitsObject?.let { put("fits_object_intended_target", it) }
            put("recorded_is_verified", entity.isVerified)
            if (entity.confidenceScore.isFinite()) put("recorded_confidence_score", entity.confidenceScore.toDouble())
            // Preserve exact original historical JSON (not a verified identity). The sanitized
            // payload remains for compatibility and its verification flag is fail-closed.
            put("recorded_payload_json_raw", entity.synthesizedDataJson)
            put("recorded_text_role", "ORIGINAL_TITLE_AND_SUMMARY_NOT_SOURCE_IDENTITY_PROOF")
        }
        put("verification_status", verificationStatus)
        put("source_count", entity.sourceCount)
        put("saved_at_utc", savedAtUtc)
        put("confidence_type", when {
            identityReview != null -> "UNASSESSED_SOURCE_IDENTITY"
            isBatchRecord -> "NOT_APPLICABLE_BATCH"
            entity.confidenceScore <= 0f || entity.confidenceScore > 1f || !entity.confidenceScore.isFinite() -> "UNKNOWN_UNASSESSED"
            effectivelyVerified -> "PIPELINE_ASSESSED"
            else -> "SUBJECTIVE_UNVALIDATED"
        })
        if (identityReview == null && !isBatchRecord && entity.confidenceScore.isFinite() && entity.confidenceScore > 0f && entity.confidenceScore <= 1f) {
            put("confidence_value", entity.confidenceScore.toDouble())
        } else {
            put("confidence_value", org.json.JSONObject.NULL)
        }
        put("summary", entity.summary)
        put("observer_notes", entity.observerNotes)
        put("payload", sanitizedPayload)
    }.toString(2)
}
