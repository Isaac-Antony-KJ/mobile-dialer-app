package com.example.dialer;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.example.dialer.QueueAdapter;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.biometric.BiometricPrompt;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

import com.google.android.material.bottomappbar.BottomAppBar;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import android.widget.ImageView;
import android.telephony.PhoneStateListener;
import android.telephony.TelephonyManager;

import com.google.android.material.imageview.ShapeableImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.Timer;
import java.util.TimerTask;

public class MainActivity extends AppCompatActivity {

    // ---------- Constants ----------
    private static final String TAG = "MainActivity";
    private static final int PERM_READ_CONTACTS = 101;
    private static final int PERM_CALL_PHONE = 102;
    private static final int PERM_READ_PHONE_STATE = 103;
    private static final int ACT_PICK_SPREADSHEET = 201;

    private static final String PREFS_THEME = "queue_dialer_theme";
    private static final String PREFS_SESSION = "queue_dialer_session";

    private static final String[] OUTCOME_KEYS = {"answered", "no-answer", "voicemail", "callback"};
    private static final String[] OUTCOME_LABELS = {"✓ Answered", "✕ No answer", "◐ Voicemail", "↻ Call back"};

    // Color resource IDs (day/night resolved automatically by ContextCompat)
    private static final int RES_ANSWERED = R.color.queue_outcome_answered;
    private static final int RES_NOANSWER = R.color.queue_outcome_noanswer;
    private static final int RES_VOICEMAIL = R.color.queue_outcome_voicemail;
    private static final int RES_CALLBACK = R.color.queue_outcome_callback;
    private static final int RES_SKIPPED = R.color.queue_outcome_skipped;
    private static final int RES_BOARD_IDLE = R.color.queue_board_idle;
    private static final int RES_BOARD_CURRENT = R.color.queue_board_current;
    private static final int RES_MUTED = R.color.queue_muted;
    private static final int RES_TEXT_PRIMARY = R.color.queue_text_primary;

    // ---------- Tabs ----------
    private enum Tab { CHATS, CALL, QUEUE, GROUPS, HISTORY }
    private Tab currentTab = Tab.CHATS;
    private boolean chatsShowingSearch = false; // sub-state: false = upload card, true = select card

    // ---------- Auto-dial State Machine ----------
    private enum AutoDialState {
        IDLE,           // Not started
        READY,          // Ready to start auto-dial (first call)
        DIALING,        // Currently placing a call
        CALL_ACTIVE,    // Call connected, timer running
        CALL_ENDED,     // Call ended, awaiting outcome
        AWAITING_OUTCOME, // User must log outcome before next call
        COUNTDOWN,      // Countdown between calls
        PAUSED,         // User paused auto-dial
        STOPPED,        // User stopped auto-dial
        COMPLETED       // All calls completed
    }
    private AutoDialState autoDialState = AutoDialState.IDLE;
    private Timer countdownTimer;
    private int countdownSeconds = 0;
    private static final int DEFAULT_COUNTDOWN_SECONDS = 10;

    // ---------- State ----------
    private boolean darkMode = false;
    private boolean timerRunning = false;
    private long elapsedBeforePause = 0;
    private long timerStart = 0;
    private Timer timer;
    private int currentIndex = -1;
    private boolean isBiometricLocked = false;

    // Call-end detection via telephony state
    private TelephonyManager telephonyManager;
    private PhoneStateListener phoneStateListener;
    private boolean _telephonyRegistered = false;

    private final List<Contact> masterContacts = new ArrayList<>();
    private final List<Contact> filteredContacts = new ArrayList<>();
    private final Set<Integer> selectedIds = new LinkedHashSet<>();
    private final List<QueueItem> callQueue = new ArrayList<>();
    private final List<SessionStore.UndoEntry> undoHistory = new ArrayList<>();

    private GroupStore groupStore;
    private SessionStore sessionStore;
    private HistoryStore historyStore;

    // ---------- Views ----------
    private View uploadCard, searchCard, activePanel, queueCard, reportCard, groupsCard, historyCard;
    private FrameLayout content;
    private View timerPill;
    private TextView timerText;
    private View timerDot;
    private View themeBtn;
    private View btnSaveGroupHeader;
    private View btnClearQueueHeader;
    private final ExecutorService spreadsheetExec = Executors.newSingleThreadExecutor();
    private final AtomicBoolean spreadsheetLoading = new AtomicBoolean(false);

    // Upload/Contacts tab (fragment_upload.xml)
    private MaterialCardView cardImportContacts;
    private MaterialCardView cardSpreadsheet;
    private MaterialButton btnPickFile;
    private MaterialButton btnManualEntry;

    // Search tab (fragment_search.xml)
    private EditText searchBox;
    private ListView masterListView;
    private TextView selectCount;
    private View selectAllBtn;
    private View clearSelBtn;
    private MaterialButton createQueueBtn;

    // Active Call tab (fragment_active_call.xml) - Hero views
    private ShapeableImageView ivContactAvatar;
    private ShapeableImageView ivContactAvatarCollapsed;
    private TextView tvContactName;
    private TextView tvContactPhone;
    private TextView tvCallTimer;
    private TextView tvCallStatus;
    private TextView tvContactNameCollapsed;
    private TextView tvCallTimerCollapsed;
    private TextView tvCallStatusCollapsed;
    private View pulseRing;
    private android.animation.Animator currentPulseAnim;
    private View callStatusBadge;
    private View heroExpanded;
    private View toolbarCollapsed;

    // Active Call tab - Cards
    private MaterialCardView cardNotes;
    private MaterialCardView cardOutcomes;
    private MaterialCardView cardQueueProgress;

    // Active Call tab - Notes
    private TextInputEditText etNotes;

    // Active Call tab - Outcomes
    private MaterialButton btnOutcomeAnswered;
    private MaterialButton btnOutcomeNoAnswer;
    private MaterialButton btnOutcomeVoicemail;
    private MaterialButton btnOutcomeCallback;
    private MaterialButton btnOutcomeSkipped;

    // Active Call tab - Queue Progress
    private TextView tvQueueProgressTitle;
    private TextView tvQueueProgressCount;
    private LinearLayout queueProgressChips;

    // Active Call tab - Bottom bar & FABs
    private BottomAppBar bottomAppBar;
    private MaterialButton btnBack;
    private MaterialButton btnSessionMenu;
    private FloatingActionButton fabRedial;
    private FloatingActionButton fabCallNow;

    // Queue tab (fragment_queue.xml)
    private ListView queueListView;
    private View queueEmptyView;
    private TextInputEditText etManualName;
    private TextInputEditText etManualPhone;
    private MaterialButton btnAddToQueue;
    private TextView tvQueueStats;
    private MaterialButton btnStartCalling;

    // Groups tab (fragment_groups.xml)
    private TextInputEditText etGroupName;
    private MaterialButton btnSaveGroup;
    private ListView groupsListView;
    private View groupsEmptyView;

    // History tab (fragment_history.xml)
    private ListView historyListView;
    private View historyEmptyView;

    // Report (fragment_report.xml)
    private LinearLayout statGrid;
    private LinearLayout reportGroups;
    private MaterialButton copyBtn;
    private MaterialButton whatsappBtn;
    private MaterialButton downloadTxtBtn;
    private MaterialButton downloadCsvBtn;
    private MaterialButton newSessionBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Load and apply theme BEFORE super.onCreate() and setContentView() to avoid
        // theme mismatch crashes during view inflation (especially on cold start in dark mode)
        loadTheme();
        AppCompatDelegate.setDefaultNightMode(darkMode ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);

        super.onCreate(savedInstanceState);

        // Initialize stores after super.onCreate() so Context is valid
        this.groupStore = new GroupStore(this);
        this.sessionStore = new SessionStore(this);
        this.historyStore = new HistoryStore(this);

        setContentView(R.layout.activity_main);
        bindViews();
        // applyTheme() now only updates the theme button tint since night mode is already set
        applyTheme();
        restoreSession();
        setupListeners();
        setupBottomNav();
        showTab(Tab.CHATS);
        _deferredRegisterTelephonyIfNeeded();
    }

    private void bindViews() {
        content = findViewById(R.id.content_container);
        LayoutInflater inf = LayoutInflater.from(this);

        // Tab 1: Chats (Import + Select) - fragment_upload.xml
        uploadCard = inf.inflate(R.layout.fragment_upload, content, false);
        cardImportContacts = uploadCard.findViewById(R.id.cardImportContacts);
        cardSpreadsheet = uploadCard.findViewById(R.id.cardSpreadsheet);
        btnPickFile = uploadCard.findViewById(R.id.btnPickFile);
        btnManualEntry = uploadCard.findViewById(R.id.btnManualEntry);

        searchCard = inf.inflate(R.layout.fragment_search, content, false);
        searchBox = searchCard.findViewById(R.id.search_box);
        masterListView = searchCard.findViewById(R.id.master_list);
        selectCount = searchCard.findViewById(R.id.select_count);
        selectAllBtn = searchCard.findViewById(R.id.select_all);
        clearSelBtn = searchCard.findViewById(R.id.clear_selection);
        createQueueBtn = searchCard.findViewById(R.id.create_queue_btn);

        // Tab 2: Call (Active call panel) - NEW DESIGN
        activePanel = inf.inflate(R.layout.fragment_active_call, content, false);

        // Hero views
        ivContactAvatar = activePanel.findViewById(R.id.ivContactAvatar);
        ivContactAvatarCollapsed = activePanel.findViewById(R.id.ivContactAvatarCollapsed);
        tvContactName = activePanel.findViewById(R.id.tvContactName);
        tvContactPhone = activePanel.findViewById(R.id.tvContactPhone);
        tvCallTimer = activePanel.findViewById(R.id.tvCallTimer);
        tvCallStatus = activePanel.findViewById(R.id.tvCallStatus);
        tvContactNameCollapsed = activePanel.findViewById(R.id.tvContactNameCollapsed);
        tvCallTimerCollapsed = activePanel.findViewById(R.id.tvCallTimerCollapsed);
        tvCallStatusCollapsed = activePanel.findViewById(R.id.tvCallStatusCollapsed);
        pulseRing = activePanel.findViewById(R.id.pulseRing);
        callStatusBadge = activePanel.findViewById(R.id.callStatusBadge);
        heroExpanded = activePanel.findViewById(R.id.heroExpanded);
        toolbarCollapsed = activePanel.findViewById(R.id.toolbarCollapsed);

        // Cards
        cardNotes = activePanel.findViewById(R.id.cardNotes);
        cardOutcomes = activePanel.findViewById(R.id.cardOutcomes);
        cardQueueProgress = activePanel.findViewById(R.id.cardQueueProgress);

        // Notes
        etNotes = activePanel.findViewById(R.id.etNotes);

        // Outcomes
        btnOutcomeAnswered = activePanel.findViewById(R.id.btnOutcomeAnswered);
        btnOutcomeNoAnswer = activePanel.findViewById(R.id.btnOutcomeNoAnswer);
        btnOutcomeVoicemail = activePanel.findViewById(R.id.btnOutcomeVoicemail);
        btnOutcomeCallback = activePanel.findViewById(R.id.btnOutcomeCallback);
        btnOutcomeSkipped = activePanel.findViewById(R.id.btnOutcomeSkipped);

        // Queue progress
        tvQueueProgressTitle = activePanel.findViewById(R.id.tvQueueProgressTitle);
        tvQueueProgressCount = activePanel.findViewById(R.id.tvQueueProgressCount);
        queueProgressChips = activePanel.findViewById(R.id.queueProgressChips);

        // Bottom bar
        bottomAppBar = activePanel.findViewById(R.id.bottomAppBar);
        btnBack = activePanel.findViewById(R.id.btnBack);
        btnSessionMenu = activePanel.findViewById(R.id.btnSessionMenu);

        // FABs
        fabRedial = activePanel.findViewById(R.id.fabRedial);
        fabCallNow = activePanel.findViewById(R.id.fabCallNow);

        // Tab 3: Queue
        queueCard = inf.inflate(R.layout.fragment_queue, content, false);
        queueListView = queueCard.findViewById(R.id.listQueue);
        queueEmptyView = queueCard.findViewById(R.id.emptyQueue);
        etManualName = queueCard.findViewById(R.id.etManualName);
        etManualPhone = queueCard.findViewById(R.id.etManualPhone);
        btnAddToQueue = queueCard.findViewById(R.id.btnAddToQueue);
        tvQueueStats = queueCard.findViewById(R.id.tvQueueStats);
        btnStartCalling = queueCard.findViewById(R.id.btnStartCalling);

        // Tab 4: Groups
        groupsCard = inf.inflate(R.layout.fragment_groups, content, false);
        etGroupName = groupsCard.findViewById(R.id.etGroupName);
        btnSaveGroup = groupsCard.findViewById(R.id.btnSaveGroup);
        groupsListView = groupsCard.findViewById(R.id.listGroups);
        groupsEmptyView = groupsCard.findViewById(R.id.emptyGroups);

        // Tab 5: History
        historyCard = inf.inflate(R.layout.fragment_history, content, false);
        historyListView = historyCard.findViewById(R.id.listHistory);
        historyEmptyView = historyCard.findViewById(R.id.emptyHistory);

        // Report (shown modally or as part of call flow)
        reportCard = inf.inflate(R.layout.fragment_report, content, false);
        statGrid = reportCard.findViewById(R.id.stat_grid);
        reportGroups = reportCard.findViewById(R.id.report_groups);
        copyBtn = reportCard.findViewById(R.id.copy_btn);
        whatsappBtn = reportCard.findViewById(R.id.whatsapp_btn);
        downloadTxtBtn = reportCard.findViewById(R.id.download_txt_btn);
        downloadCsvBtn = reportCard.findViewById(R.id.download_csv_btn);
        newSessionBtn = reportCard.findViewById(R.id.new_session_btn);

        // Shared header views
        timerPill = findViewById(R.id.timer_pill);
        timerText = findViewById(R.id.timer_text);
        timerDot = findViewById(R.id.timer_dot);
        themeBtn = findViewById(R.id.theme_btn);
        btnSaveGroupHeader = findViewById(R.id.btn_save_group_header);
        btnClearQueueHeader = findViewById(R.id.btn_clear_queue_header);

        // Add all tab views to container (reportCard is shown in a dialog, not added here)
        content.addView(uploadCard);
        content.addView(searchCard);
        content.addView(activePanel);
        content.addView(queueCard);
        content.addView(groupsCard);
        content.addView(historyCard);
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private void loadTheme() {
        SharedPreferences sp = getSharedPreferences(PREFS_THEME, Context.MODE_PRIVATE);
        try {
            darkMode = sp.getBoolean("dark", false);
        } catch (ClassCastException e) {
            // Legacy installs wrote "true"/"false" as a String — heal in-place.
            String s = sp.getString("dark", "false");
            darkMode = Boolean.parseBoolean(s);
            sp.edit().putBoolean("dark", darkMode).apply();
        }
    }

    private void saveTheme(boolean dark) {
        getSharedPreferences(PREFS_THEME, Context.MODE_PRIVATE).edit().putBoolean("dark", dark).apply();
    }

    private void applyTheme() {
        // Night mode already set in onCreate() before setContentView()
        // This method now only updates the theme button tint
        if (themeBtn != null) {
            themeBtn.setBackgroundTintList(ContextCompat.getColorStateList(this, darkMode ? R.color.queue_slate_dark : R.color.queue_slate_light));
        }
    }

    private void setupBottomNav() {
        BottomNavigationView bottomNav = findViewById(R.id.bottom_nav);
        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_upload) showTab(Tab.CHATS);
            else if (id == R.id.nav_active) showTab(Tab.CALL);
            else if (id == R.id.nav_queue) showTab(Tab.QUEUE);
            else if (id == R.id.nav_groups) showTab(Tab.GROUPS);
            else if (id == R.id.nav_history) showTab(Tab.HISTORY);
            return true;
        });
    }

    private void showTab(Tab tab) {
        currentTab = tab;
        boolean isChats = tab == Tab.CHATS;
        boolean isCall = tab == Tab.CALL;
        boolean isQueue = tab == Tab.QUEUE;
        boolean isGroups = tab == Tab.GROUPS;
        boolean isHistory = tab == Tab.HISTORY;

        if (isChats) {
            uploadCard.setVisibility(chatsShowingSearch ? View.GONE : View.VISIBLE);
            searchCard.setVisibility(chatsShowingSearch ? View.VISIBLE : View.GONE);
        } else {
            uploadCard.setVisibility(View.GONE);
            searchCard.setVisibility(View.GONE);
        }
        activePanel.setVisibility(isCall ? View.VISIBLE : View.GONE);
        queueCard.setVisibility(isQueue ? View.VISIBLE : View.GONE);
        groupsCard.setVisibility(isGroups ? View.VISIBLE : View.GONE);
        historyCard.setVisibility(isHistory ? View.VISIBLE : View.GONE);
        reportCard.setVisibility(View.GONE); // report shown modally

        boolean showHeaderBtns = isQueue && !callQueue.isEmpty();
        btnSaveGroupHeader.setVisibility(showHeaderBtns ? View.VISIBLE : View.GONE);
        btnClearQueueHeader.setVisibility(showHeaderBtns ? View.VISIBLE : View.GONE);

        // Refresh tab-specific content
        if (isChats) {
            refreshMasterList();
        } else if (isCall) {
            refreshActivePanel();
        } else if (isQueue) {
            refreshQueueList();
            refreshGroupsList();
        } else if (isGroups) {
            refreshGroupsListTab();
        } else if (isHistory) {
            refreshHistoryList();
        }
    }

    private void setupListeners() {
        // Theme toggle
        themeBtn.setOnClickListener(v -> {
            darkMode = !darkMode;
            saveTheme(darkMode);
            applyTheme();
            recreate(); // easiest way to re-inflate with new theme
        });

        // Header quick-actions (queue-specific)
        btnSaveGroupHeader.setOnClickListener(v -> showSaveGroupDialog());
        btnClearQueueHeader.setOnClickListener(v -> confirmClearQueue());

        // Upload tab - Import contacts card
        cardImportContacts.setOnClickListener(v -> openContactMultiSelect());

        // Upload tab - Spreadsheet card (and the button inside it)
        cardSpreadsheet.setOnClickListener(v -> openSpreadsheetPicker());
        btnPickFile.setOnClickListener(v -> openSpreadsheetPicker());

        // Upload tab - Manual entry button (skip to queue tab)
        btnManualEntry.setOnClickListener(v -> showTab(Tab.QUEUE));

        // Search tab
        searchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { filterContacts(s.toString()); }
            @Override public void afterTextChanged(Editable s) {}
        });

        // Select all / clear
        selectAllBtn.setOnClickListener(v -> {
            for (Contact c : filteredContacts) selectedIds.add(c.id);
            refreshMasterList();
        });
        clearSelBtn.setOnClickListener(v -> {
            selectedIds.clear();
            refreshMasterList();
        });

        // Create queue from selection
        createQueueBtn.setOnClickListener(v -> generateQueue());

        // Queue tab - Manual add
        btnAddToQueue.setOnClickListener(v -> addManualNumber());

        // Queue tab - Start calling (jump to the live call panel)
        btnStartCalling.setOnClickListener(v -> {
            if (autoDialState == AutoDialState.COUNTDOWN || autoDialState == AutoDialState.READY
                    || autoDialState == AutoDialState.PAUSED || autoDialState == AutoDialState.DIALING
                    || autoDialState == AutoDialState.CALL_ACTIVE) {
                showTab(Tab.CALL); // session already in progress — just show it
            } else {
                startAutoDial(); // starts the session; toasts on empty queue / missing permission
            }
        });

        // Groups tab - Save group
        btnSaveGroup.setOnClickListener(v -> saveCurrentQueueAsGroup());

        // Active Call tab - NEW DESIGN
        // Primary actions (FABs)
        fabCallNow.setOnClickListener(v -> {
            if (autoDialState == AutoDialState.IDLE || autoDialState == AutoDialState.STOPPED || autoDialState == AutoDialState.COMPLETED) {
                startAutoDial();
            } else if (autoDialState == AutoDialState.READY || autoDialState == AutoDialState.COUNTDOWN) {
                cancelCountdown();
                placeNextCall();
            } else if (autoDialState == AutoDialState.PAUSED) {
                resumeAutoDial();
            } else {
                // During active call, this acts as redial
                redialCurrent();
            }
        });
        fabRedial.setOnClickListener(v -> redialCurrent());

        // Notes
        etNotes.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { updateNote(s.toString()); }
            @Override public void afterTextChanged(Editable s) {}
        });

        // Outcome buttons
        btnOutcomeAnswered.setOnClickListener(v -> logOutcome("answered"));
        btnOutcomeNoAnswer.setOnClickListener(v -> logOutcome("no-answer"));
        btnOutcomeVoicemail.setOnClickListener(v -> logOutcome("voicemail"));
        btnOutcomeCallback.setOnClickListener(v -> logOutcome("callback"));
        btnOutcomeSkipped.setOnClickListener(v -> logOutcome("skipped"));

        // Bottom bar
        btnBack.setOnClickListener(v -> undoLast());
        btnSessionMenu.setOnClickListener(v -> showPauseEndModal());

        // Report
        copyBtn.setOnClickListener(v -> copyReport());
        whatsappBtn.setOnClickListener(v -> sendWhatsApp());
        downloadTxtBtn.setOnClickListener(v -> downloadReport("txt"));
        downloadCsvBtn.setOnClickListener(v -> downloadReport("csv"));
        newSessionBtn.setOnClickListener(v -> confirmNewSession());


        // Back press
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (currentTab == Tab.CHATS) {
                    if (chatsShowingSearch) {
                        // Go back to the upload sub-view
                        chatsShowingSearch = false;
                        showTab(Tab.CHATS);
                    } else {
                        finish();
                    }
                } else if (currentTab == Tab.CALL) {
                    showPauseEndModal();
                } else if (currentTab == Tab.QUEUE) {
                    showTab(Tab.CHATS);
                } else if (currentTab == Tab.GROUPS) {
                    showTab(Tab.CHATS);
                } else if (currentTab == Tab.HISTORY) {
                    showTab(Tab.CHATS);
                } else {
                    finish();
                }
            }
        });
    }

    // ---------- Spreadsheet ----------
    private void openSpreadsheetPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-excel", "text/csv", "application/csv"
        });
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, ACT_PICK_SPREADSHEET);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        if (requestCode == ACT_PICK_SPREADSHEET) {
            if (spreadsheetLoading.compareAndSet(false, true)) {
                runOnUiThread(() -> toast(R.string.toast_reading_file));
                spreadsheetExec.execute(() -> {
                    try {
                        SpreadsheetParser.Result r = SpreadsheetParser.parse(this, data.getData());
                        if (r.error != null) {
                            runOnUiThread(() -> toast(r.error));
                        } else {
                            runOnUiThread(() -> {
                                masterContacts.clear();
                                masterContacts.addAll(r.contacts);
                                selectedIds.clear();
                                chatsShowingSearch = !r.contacts.isEmpty();
                                filterContacts("");
                                showTab(Tab.CHATS);
                            });
                        }
                    } catch (Throwable t) {
                        runOnUiThread(() -> toast(getString(R.string.file_read_error_detail) + ": " + t.getMessage()));
                    } finally {
                        spreadsheetLoading.set(false);
                    }
                });
            } else {
                toast(R.string.toast_already_processing);
            }
        }
    }

    // ---------- Device contacts: in-app multi-select ----------
    // The native ACTION_PICK picker only returns one contact, so we query the
    // device contact list ourselves and show a multi-select dialog.

    private static final int PAGE_SIZE = 100;
    /** Phones checked in the current device-contacts picker session; shared across pages. */
    private final Set<String> pickerPickedPhones = new HashSet<>();
    /** The currently showing contact-picker dialog, so a re-show can dismiss the old one instead of stacking. */
    private AlertDialog contactPickerDialog;

    private void openContactMultiSelect() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.READ_CONTACTS}, PERM_READ_CONTACTS);
            return;
        }
        pickerPickedPhones.clear();
        final String[] projection = {
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        };
        final String sortOrder = ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME
                + " COLLATE LOCALIZED ASC, " + ContactsContract.CommonDataKinds.Phone.NUMBER + " ASC";
        List<Contact> all;
        try (Cursor cursor = getContentResolver().query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection, null, null, sortOrder)) {
            all = new ArrayList<>();
            while (cursor != null && cursor.moveToNext()) {
                String phone = sanitizePhone(cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)));
                if (phone.isEmpty()) continue;
                String name = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME));
                all.add(new Contact(-1, name == null || name.isEmpty() ? "Unknown" : name, phone));
            }
        } catch (Exception e) {
            // Permission granted but the provider refused the read (e.g. a system
            // privacy guard on OEM skins). Log it so the real cause is never swallowed.
            Log.e(TAG, "Failed to query contacts", e);
            toast(R.string.toast_could_not_read_contacts);
            return;
        }
        if (all.isEmpty()) {
            toast(R.string.toast_no_contacts_found);
            return;
        }
        try {
            showContactPicker(0, all);
        } catch (Exception e) {
            Log.e(TAG, "Failed to show contact picker dialog", e);
            toast(R.string.toast_could_not_show_dialog);
        }
    }

    private void showContactPicker(int page, List<Contact> allContacts) {
        int from = page * PAGE_SIZE;
        int to = Math.min(from + PAGE_SIZE, allContacts.size());
        List<Contact> pageContacts = from >= allContacts.size()
                ? List.of()
                : allContacts.subList(from, to);
        final boolean hasPrev = page > 0;
        final boolean hasNext = to < allContacts.size();
        final Set<String> picked = pickerPickedPhones;

        // Dedupe against what's already in the master list
        Set<String> existing = new HashSet<>();
        for (Contact c : masterContacts) existing.add(c.phone);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(4), dp(4), dp(4), 0);

        ListView list = new ListView(this);
        list.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
        list.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return pageContacts.size(); }
            @Override public Object getItem(int pos) { return pageContacts.get(pos); }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View v, ViewGroup parent) {
                Contact c = pageContacts.get(pos);
                if (v == null) {
                    v = LayoutInflater.from(MainActivity.this).inflate(android.R.layout.simple_list_item_multiple_choice, parent, false);
                }
                TextView tv = v.findViewById(android.R.id.text1);
                if (existing.contains(c.phone)) {
                    tv.setText(c.name + getString(R.string.contact_already_queued, c.phone));
                    tv.setAlpha(0.5f);
                    v.setEnabled(false);
                } else {
                    tv.setText(c.name + "\n" + c.phone);
                    tv.setAlpha(1f);
                    v.setEnabled(true);
                }
                return v;
            }
        });
        for (int i = 0; i < pageContacts.size(); i++) {
            Contact c = pageContacts.get(i);
            if (!existing.contains(c.phone)) list.setItemChecked(i, picked.contains(c.phone));
        }
        list.setOnItemClickListener((parent, view, pos, id) -> {
            Contact c = pageContacts.get(pos);
            if (existing.contains(c.phone)) return;
            if (list.isItemChecked(pos)) picked.add(c.phone);
            else picked.remove(c.phone);
            // Keep the confirm button's count in sync as items are toggled
            if (contactPickerDialog != null && contactPickerDialog.isShowing()) {
                contactPickerDialog.getButton(AlertDialog.BUTTON_POSITIVE).setText(
                        picked.isEmpty() ? getString(R.string.btn_add_selected)
                                        : getString(R.string.add_selected_count, picked.size()));
            }
        });

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);

        MaterialButton btnPrev = new MaterialButton(this);
        btnPrev.setText(getString(R.string.contact_page_prev));
        btnPrev.setEnabled(hasPrev);
        btnPrev.setOnClickListener(v -> showContactPicker(page - 1, allContacts));

        TextView pageInfo = new TextView(this);
        pageInfo.setText(getString(R.string.contact_page_of, page + 1, (allContacts.size() + PAGE_SIZE - 1) / PAGE_SIZE));
        pageInfo.setPadding(dp(12), 0, dp(12), 0);
        pageInfo.setGravity(android.view.Gravity.CENTER);

        MaterialButton btnNext = new MaterialButton(this);
        btnNext.setText(getString(R.string.contact_page_next));
        btnNext.setEnabled(hasNext);
        btnNext.setOnClickListener(v -> showContactPicker(page + 1, allContacts));

        MaterialButton btnAddAll = new MaterialButton(this);
        btnAddAll.setText(getString(R.string.contact_page_add_all));
        btnAddAll.setOnClickListener(v -> {
            for (Contact c : pageContacts) {
                if (!existing.contains(c.phone)) picked.add(c.phone);
            }
            showContactPicker(page, allContacts); // refresh check states
        });

        row.addView(btnPrev, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(pageInfo);
        row.addView(btnNext, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(btnAddAll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        content.addView(list);
        content.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final int[] addedCount = {0};
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.contact_import_title)
                .setView(content)
                .setNegativeButton(R.string.cancel, null)
                .setNeutralButton(R.string.clear, (d, w) -> { pickerPickedPhones.clear(); showContactPicker(page, allContacts); })
                .setPositiveButton(R.string.btn_add_selected, null);
        AlertDialog dialog = builder.create();
        if (contactPickerDialog != null && contactPickerDialog.isShowing()) contactPickerDialog.dismiss();
        dialog.show();
        contactPickerDialog = dialog;
        dialog.setOnDismissListener(d -> { if (d == contactPickerDialog) contactPickerDialog = null; });
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            for (Contact c : allContacts) {
                if (!picked.contains(c.phone)) continue;
                Contact m = new Contact(masterContacts.size(), c.name, c.phone);
                masterContacts.add(m);
                selectedIds.add(m.id);
                addedCount[0]++;
            }
            pickerPickedPhones.clear();
            if (addedCount[0] > 0) {
                chatsShowingSearch = true;
                filterContacts("");
                toast(getString(R.string.contacts_added_count, addedCount[0]));
                showTab(Tab.CHATS);
            } else {
                toast(R.string.toast_no_contacts_selected);
            }
            dialog.dismiss();
        });
        updatePickCount(dialog, picked.size());
    }

    private void updatePickCount(AlertDialog dialog, int count) {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText(
                count == 0 ? getString(R.string.btn_add_selected) : getString(R.string.add_selected_count, count));
    }

    // ---------- Contact list ----------
    private void filterContacts(String query) {
        filteredContacts.clear();
        String q = query.toLowerCase().trim();
        if (q.isEmpty()) {
            filteredContacts.addAll(masterContacts);
        } else {
            for (Contact c : masterContacts) {
                if (c.name.toLowerCase().contains(q) || c.phone.contains(q)) {
                    filteredContacts.add(c);
                }
            }
        }
        refreshMasterList();
    }

    private void refreshMasterList() {
        masterListView.setItemChecked(-1, false);
        final Set<Integer> selSnapshot = new HashSet<>(selectedIds);
        masterListView.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return filteredContacts.size(); }
            @Override public Object getItem(int pos) { return filteredContacts.get(pos); }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View v, ViewGroup parent) {
                Contact c = filteredContacts.get(pos);
                if (v == null) {
                    v = LayoutInflater.from(MainActivity.this).inflate(android.R.layout.simple_list_item_multiple_choice, parent, false);
                }
                TextView tv = v.findViewById(android.R.id.text1);
                tv.setText(c.name + "\n" + c.phone);
                return v;
            }
        });
        for (int i = 0; i < filteredContacts.size(); i++) {
            masterListView.setItemChecked(i, selSnapshot.contains(filteredContacts.get(i).id));
        }
        masterListView.setOnItemClickListener((parent, view, pos, id) -> {
            Contact c = filteredContacts.get(pos);
            if (masterListView.isItemChecked(pos)) {
                selectedIds.add(c.id);
            } else {
                selectedIds.remove(c.id);
            }
            updateSelectCount();
        });
        updateSelectCount();
    }

    private void updateSelectCount() {
        selectCount.setText(getString(R.string.selected_count, selectedIds.size()));
        createQueueBtn.setEnabled(!selectedIds.isEmpty());
    }

    private void generateQueue() {
        callQueue.clear();
        for (Integer id : selectedIds) {
            for (Contact c : masterContacts) {
                if (c.id == id) {
                    callQueue.add(new QueueItem(c.name, c.phone));
                    break;
                }
            }
        }
        if (callQueue.isEmpty()) { toast(R.string.toast_select_at_least_one); return; }
        currentIndex = 0;
        showTab(Tab.CALL);
        refreshActivePanel();
        refreshGroupsList();
        saveState();
    }

    private void refreshQueueList() {
        queueListView.setAdapter(new QueueAdapter(this, callQueue, currentIndex, new QueueAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(int position) {
                // Optionally handle item click - could jump to that item in active tab
                if (position == currentIndex && "pending".equals(callQueue.get(position).status)) {
                    showTab(Tab.CALL);
                }
            }

            @Override
            public void onItemLongClick(int position) {
                // Long press to show context menu for this item
                showQueueItemMenu(position);
            }
        }));
        updateQueueStats();
    }

    private void updateQueueStats() {
        int queued = 0;
        int done = 0;
        for (QueueItem item : callQueue) {
            if ("pending".equals(item.status)) queued++;
            else done++;
        }
        tvQueueStats.setText(getString(R.string.queued_done_stats, queued, done));
        queueEmptyView.setVisibility(callQueue.isEmpty() ? View.VISIBLE : View.GONE);
        queueListView.setVisibility(callQueue.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private int getColorOutcome(String status, boolean isCurrent) {
        if ("pending".equals(status)) return isCurrent ? ContextCompat.getColor(this, RES_BOARD_CURRENT) : ContextCompat.getColor(this, RES_BOARD_IDLE);
        if ("answered".equals(status)) return ContextCompat.getColor(this, RES_ANSWERED);
        if ("no-answer".equals(status)) return ContextCompat.getColor(this, RES_NOANSWER);
        if ("voicemail".equals(status)) return ContextCompat.getColor(this, RES_VOICEMAIL);
        if ("callback".equals(status)) return ContextCompat.getColor(this, RES_CALLBACK);
        if ("skipped".equals(status)) return ContextCompat.getColor(this, RES_SKIPPED);
        return ContextCompat.getColor(this, RES_BOARD_IDLE);
    }

    private void refreshActivePanel() {
        // Check if we have a pending contact
        boolean doneOrEmpty = currentIndex < 0 || currentIndex >= callQueue.size() || !"pending".equals(callQueue.get(currentIndex).status);

        // NEW DESIGN - Update hero section
        if (doneOrEmpty) {
            // Empty/complete state
            tvContactName.setText(callQueue.isEmpty() ? R.string.no_one_queued : R.string.all_calls_done);
            tvContactNameCollapsed.setText(callQueue.isEmpty() ? R.string.no_one_queued : R.string.all_logged);
            tvContactPhone.setText("—");
            tvCallTimer.setText("00:00");
            tvCallTimerCollapsed.setText("00:00");
            tvCallStatus.setText(callQueue.isEmpty() ? R.string.call_status_ready : R.string.call_status_complete);
            tvCallStatusCollapsed.setText(callQueue.isEmpty() ? R.string.call_status_ready : R.string.call_status_complete);
            tvCallStatus.setBackgroundResource(R.drawable.pill_accent);
            tvCallStatusCollapsed.setBackgroundResource(R.drawable.pill_accent);

            // Hide pulse ring when not in active call
            pulseRing.setVisibility(View.GONE);
            callStatusBadge.setVisibility(View.GONE);

            // Disable actions
            fabCallNow.setEnabled(false);
            fabCallNow.setVisibility(View.GONE);
            fabRedial.setEnabled(false);
            fabRedial.setVisibility(View.GONE);
            btnOutcomeAnswered.setEnabled(false);
            btnOutcomeNoAnswer.setEnabled(false);
            btnOutcomeVoicemail.setEnabled(false);
            btnOutcomeCallback.setEnabled(false);
            btnOutcomeSkipped.setEnabled(false);
            etNotes.setEnabled(false);
            btnBack.setEnabled(false);
            btnBack.setVisibility(View.GONE);
            cardOutcomes.setVisibility(View.GONE);
        } else {
            QueueItem it = callQueue.get(currentIndex);
            // Hero expanded
            tvContactName.setText(it.name);
            tvContactPhone.setText(it.phone);

            // Status pill reflects auto-dial state machine
            String statusLabel;
            if (autoDialState == AutoDialState.COUNTDOWN) {
                statusLabel = getString(R.string.next_call_in, Math.max(countdownSeconds, 1));
            } else if (autoDialState == AutoDialState.PAUSED) {
                statusLabel = getString(R.string.call_status_paused);
            } else if (autoDialState == AutoDialState.DIALING || autoDialState == AutoDialState.CALL_ACTIVE) {
                statusLabel = getString(R.string.call_status_on_call);
            } else {
                statusLabel = getString(R.string.call_status_auto_dial);
            }
            tvCallStatus.setText(statusLabel);
            tvCallStatus.setBackgroundResource(R.drawable.pill_accent);

            // Hero collapsed
            tvContactNameCollapsed.setText(it.name);
            long totalSecs = elapsedBeforePause + (timerRunning ? (System.currentTimeMillis() - timerStart) / 1000 : 0);
            String mm = String.format(Locale.US, "%02d", totalSecs / 60);
            String ss = String.format(Locale.US, "%02d", totalSecs % 60);
            tvCallTimerCollapsed.setText(mm + ":" + ss);
            tvCallStatusCollapsed.setText(statusLabel);
            tvCallStatusCollapsed.setBackgroundResource(R.drawable.pill_accent);

            // Pulse ring only while a call is actually active
            boolean callInProgress = autoDialState == AutoDialState.DIALING || autoDialState == AutoDialState.CALL_ACTIVE;
            pulseRing.setVisibility(callInProgress ? View.VISIBLE : View.GONE);
            callStatusBadge.setVisibility(callInProgress ? View.VISIBLE : View.GONE);
            if (!callInProgress) {
                if (currentPulseAnim != null) { currentPulseAnim.cancel(); currentPulseAnim = null; }
                pulseRing.setScaleX(1f); pulseRing.setScaleY(1f); pulseRing.setAlpha(0.6f);
            } else if (currentPulseAnim == null) {
                startPulseAnimation();
            }

            // Enable actions
            fabCallNow.setEnabled(true);
            fabCallNow.setVisibility(View.VISIBLE);
            // Outcomes card is reachable only when there is a pending item to log
            cardOutcomes.setVisibility(View.VISIBLE);
            btnOutcomeAnswered.setEnabled(true);
            btnOutcomeNoAnswer.setEnabled(true);
            btnOutcomeVoicemail.setEnabled(true);
            btnOutcomeCallback.setEnabled(true);
            btnOutcomeSkipped.setEnabled(true);
            etNotes.setEnabled(true);
            etNotes.setText(it.note != null ? it.note : "");
            btnBack.setEnabled(!undoHistory.isEmpty());
            btnBack.setVisibility(!undoHistory.isEmpty() ? View.VISIBLE : View.GONE);

            // Redial FAB shown after outcome logged
            if (currentIndex > 0 && callQueue.get(currentIndex - 1).status != null && !"pending".equals(callQueue.get(currentIndex - 1).status)) {
                fabRedial.setVisibility(View.VISIBLE);
                fabRedial.setEnabled(true);
            } else {
                fabRedial.setVisibility(View.GONE);
            }
        }

        // Undo button
        btnBack.setEnabled(!undoHistory.isEmpty());

        // Timer display
        timerPill.setVisibility(timerRunning ? View.VISIBLE : View.GONE);
        updateTimerDisplay();

        // NEW: Update queue progress chips
        updateQueueProgressChips();

        refreshQueueList();
    }

    private int remainingCount() {
        int c = 0;
        for (QueueItem it : callQueue) if ("pending".equals(it.status)) c++;
        return c;
    }

    private void startTimer() {
        if (timerRunning) return;
        timerRunning = true;
        timerStart = System.currentTimeMillis();
        timer = new Timer();
        timer.scheduleAtFixedRate(new TimerTask() {
            @Override public void run() {
                runOnUiThread(() -> updateTimerDisplay());
            }
        }, 0, 1000);
        timerPill.setVisibility(View.VISIBLE);
    }

    private void pauseTimer() {
        if (!timerRunning) return;
        elapsedBeforePause += (System.currentTimeMillis() - timerStart) / 1000;
        timerRunning = false;
        timer.cancel();
        timer = null;
        if (currentPulseAnim != null) { currentPulseAnim.cancel(); currentPulseAnim = null; }
        if (pulseRing != null) { pulseRing.setScaleX(1f); pulseRing.setScaleY(1f); pulseRing.setAlpha(0.6f); }
        timerPill.setVisibility(View.VISIBLE);
        refreshActivePanel();
    }

    private void updateTimerDisplay() {
        if (timerText == null || tvCallTimer == null || tvCallTimerCollapsed == null) return;
        long secs = elapsedBeforePause + (timerRunning ? (System.currentTimeMillis() - timerStart) / 1000 : 0);
        String mm = String.format(Locale.US, "%02d", secs / 60);
        String ss = String.format(Locale.US, "%02d", secs % 60);
        timerText.setText(mm + ":" + ss);

        // Also update the new timer views
        tvCallTimer.setText(mm + ":" + ss);
        tvCallTimerCollapsed.setText(mm + ":" + ss);
    }

    private void startPulseAnimation() {
        if (pulseRing == null) return;
        if (currentPulseAnim != null) { currentPulseAnim.cancel(); currentPulseAnim = null; }
        final android.animation.ObjectAnimator scale = android.animation.ObjectAnimator.ofFloat(pulseRing, "scaleX", 1f, 1.5f);
        final android.animation.ObjectAnimator scaleY = android.animation.ObjectAnimator.ofFloat(pulseRing, "scaleY", 1f, 1.5f);
        final android.animation.ObjectAnimator alpha = android.animation.ObjectAnimator.ofFloat(pulseRing, "alpha", 0.6f, 0f);
        scale.setDuration(1500); scaleY.setDuration(1500); alpha.setDuration(1500);
        scale.start(); scaleY.start(); alpha.start();
        currentPulseAnim = new android.animation.AnimatorSet();
        ((android.animation.AnimatorSet) currentPulseAnim).playTogether(scale, scaleY, alpha);
        currentPulseAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                pulseRing.setScaleX(1f); pulseRing.setScaleY(1f); pulseRing.setAlpha(0.6f);
                boolean stillActive = (autoDialState == AutoDialState.DIALING || autoDialState == AutoDialState.CALL_ACTIVE) && timerRunning;
                if (stillActive) {
                    startPulseAnimation();
                } else { currentPulseAnim = null; }
            }
        });
        currentPulseAnim.start();
    }

    private void updateQueueProgressChips() {
        if (queueProgressChips == null || callQueue.isEmpty()) return;
        queueProgressChips.removeAllViews();

        int completed = 0;
        int pending = 0;
        for (QueueItem item : callQueue) {
            if ("pending".equals(item.status)) {
                pending++;
            } else {
                completed++;
            }
        }

        tvQueueProgressTitle.setText(getString(R.string.queue_progress_title));
        tvQueueProgressCount.setText(completed + " of " + callQueue.size() + " completed");

        // Add chips for each item (max 10 to avoid overflow)
        int maxChips = Math.min(callQueue.size(), 10);
        for (int i = 0; i < maxChips; i++) {
            QueueItem item = callQueue.get(i);
            View chip = LayoutInflater.from(this).inflate(R.layout.chip_queue_item, queueProgressChips, false);
            TextView chipName = chip.findViewById(R.id.chip_name);
            View chipStatus = chip.findViewById(R.id.chip_status);

            chipName.setText(item.name.length() > 12 ? item.name.substring(0, 12) + "…" : item.name);

            // Color the status dot based on outcome
            int colorRes;
            if ("pending".equals(item.status)) {
                colorRes = R.color.queue_board_idle;
            } else if ("answered".equals(item.status)) {
                colorRes = R.color.queue_outcome_answered;
            } else if ("no-answer".equals(item.status)) {
                colorRes = R.color.queue_outcome_noanswer;
            } else if ("voicemail".equals(item.status)) {
                colorRes = R.color.queue_outcome_voicemail;
            } else if ("callback".equals(item.status)) {
                colorRes = R.color.queue_outcome_callback;
            } else {
                colorRes = R.color.queue_outcome_skipped;
            }
            chipStatus.setBackgroundTintList(ContextCompat.getColorStateList(this, colorRes));

            // Highlight current item
            if (i == currentIndex && "pending".equals(item.status)) {
                chip.setAlpha(1f);
                chipName.setTypeface(null, android.graphics.Typeface.BOLD);
            } else {
                chip.setAlpha(0.6f);
            }

            queueProgressChips.addView(chip);
        }
    }

    private void dialCurrent() {
        if (currentIndex < 0 || currentIndex >= callQueue.size()) return;
        String phone = callQueue.get(currentIndex).phone;
        Intent intent = new Intent(Intent.ACTION_DIAL);
        intent.setData(Uri.parse("tel:" + Uri.encode(phone)));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
    }

    private void autoDialCurrent() {
        if (currentIndex < 0 || currentIndex >= callQueue.size()) return;
        String phone = callQueue.get(currentIndex).phone;
        Intent intent = new Intent(Intent.ACTION_CALL);
        intent.setData(Uri.parse("tel:" + Uri.encode(phone)));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            startActivity(intent);
        } else {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CALL_PHONE}, PERM_CALL_PHONE);
        }
    }

    private void redialCurrent() {
        dialCurrent();
    }

    private void showRedialFab() {
        if (fabRedial != null) {
            fabRedial.setVisibility(View.VISIBLE);
            fabRedial.animate().scaleX(1f).scaleY(1f).setDuration(200).start();
        }
    }

    private void hideRedialFab() {
        if (fabRedial != null) {
            fabRedial.animate().scaleX(0f).scaleY(0f).setDuration(200).withEndAction(() -> {
                fabRedial.setVisibility(View.GONE);
            }).start();
        }
    }

    private void logOutcome(String status) {
        if (currentIndex < 0 || currentIndex >= callQueue.size()) return;
        QueueItem it = callQueue.get(currentIndex);
        if (!"pending".equals(it.status)) return;

        // Add to undo history
        SessionStore.UndoEntry undoEntry = new SessionStore.UndoEntry();
        undoEntry.index = currentIndex;
        undoEntry.previousStatus = it.status;
        undoEntry.previousNote = it.note;
        undoEntry.type = "STATUS";
        undoHistory.add(undoEntry);

        it.status = status;

        // Handle auto-dial state transition
        handleCallEnded();

        // Find next pending and start countdown
        int nextPending = findNextPending(currentIndex);
        if (nextPending >= 0) {
            currentIndex = nextPending;
            startCountdown();
        } else {
            currentIndex = -1;
            autoDialState = AutoDialState.COMPLETED;
        }

        refreshActivePanel();
        saveState();
        showRedialFab(); // Show redial FAB after a call is logged
    }

    /**
     * After logging the outcome at position {@code after}, find the next pending item.
     * Searches forward wrapping around; returns -1 when nothing is left pending.
     */
    private int findNextPending(int after) {
        int n = callQueue.size();
        if (n == 0) return -1;
        for (int step = 0; step < n; step++) {
            int i = (after + 1 + step) % n;
            if ("pending".equals(callQueue.get(i).status)) return i;
        }
        return -1;
    }

    private void updateNote(String note) {
        if (currentIndex >= 0 && currentIndex < callQueue.size()) {
            QueueItem it = callQueue.get(currentIndex);
            if (it.note == null || !it.note.equals(note)) {
                SessionStore.UndoEntry undoEntry = new SessionStore.UndoEntry();
                undoEntry.index = currentIndex;
                undoEntry.previousStatus = "pending";
                undoEntry.previousNote = it.note;
                undoEntry.type = "NOTE";
                undoHistory.add(undoEntry);
                it.note = note;
                btnBack.setEnabled(!undoHistory.isEmpty());
                btnBack.setVisibility(!undoHistory.isEmpty() ? View.VISIBLE : View.GONE);
            }
            saveState();
        }
    }

    private void undoLast() {
        if (undoHistory.isEmpty()) return;
        SessionStore.UndoEntry u = undoHistory.remove(undoHistory.size() - 1);
        if (u.index < 0 || u.index >= callQueue.size()) return;
        QueueItem it = callQueue.get(u.index);
        if ("NOTE".equals(u.type)) {
            // Note-only undo: preserve current status
            it.note = u.previousNote;
        } else {
            // STATUS / REMOVE undo: restore both status and note
            it.status = u.previousStatus;
            it.note = u.previousNote;
        }
        currentIndex = u.index;
        refreshActivePanel();
        saveState();
    }

    private void showPauseEndModal() {
        String[] actions;
        Runnable onAction;
        if (isAutoDialRunning()) {
            actions = new String[]{getString(R.string.pause_session), getString(R.string.toast_auto_dial_stopped), getString(R.string.end_list_report), getString(R.string.biometric_lock_subtitle)};
            onAction = () -> {}; // no-op placeholder; selection handled in onItemClick
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.session_options)
                    .setItems(actions, (dialog, which) -> {
                        if (which == 0) pauseAutoDial();
                        else if (which == 1) stopAutoDial();
                        else if (which == 2) showReport();
                        else lockSessionWithBiometric();
                    })
                    .setPositiveButton(android.R.string.cancel, null)
                    .show();
        } else {
            actions = new String[]{getString(R.string.resume_session), getString(R.string.end_list_report), getString(R.string.biometric_lock_subtitle)};
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.session_options)
                    .setItems(actions, (dialog, which) -> {
                        if (which == 0) resumeAutoDial();
                        else if (which == 1) showReport();
                        else lockSessionWithBiometric();
                    })
                    .setPositiveButton(android.R.string.cancel, null)
                    .show();
        }
    }

    private BiometricPrompt biometricPrompt;

    private void lockSessionWithBiometric() {
        Executor executor = ContextCompat.getMainExecutor(this);
        biometricPrompt = new BiometricPrompt(this, executor, new BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationError(int errorCode, @NonNull CharSequence errString) {
                super.onAuthenticationError(errorCode, errString);
                toast(getString(R.string.toast_biometric_cancelled) + ": " + errString);
            }

            @Override
            public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                super.onAuthenticationSucceeded(result);
                // Session locked - require biometric to resume
                isBiometricLocked = true;
                saveState();
                toast(R.string.toast_session_locked);
                refreshActivePanel();
            }

            @Override
            public void onAuthenticationFailed() {
                super.onAuthenticationFailed();
                toast(R.string.toast_biometric_failed);
            }
        });

        BiometricPrompt.PromptInfo promptInfo = new BiometricPrompt.PromptInfo.Builder()
                .setTitle(getString(R.string.biometric_lock_title))
                .setSubtitle(getString(R.string.biometric_lock_subtitle))
                .setNegativeButtonText(getString(R.string.cancel))
                .build();

        biometricPrompt.authenticate(promptInfo);
    }

    private void unlockSessionWithBiometric() {
        Executor executor = ContextCompat.getMainExecutor(this);
        biometricPrompt = new BiometricPrompt(this, executor, new BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationError(int errorCode, @NonNull CharSequence errString) {
                super.onAuthenticationError(errorCode, errString);
                // Fail-open: biometric unavailable, let user continue without lock
                isBiometricLocked = false;
                saveState();
                toast(R.string.toast_biometric_unavailable);
                refreshActivePanel();
            }

            @Override
            public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                super.onAuthenticationSucceeded(result);
                isBiometricLocked = false;
                saveState();
                toast(R.string.toast_session_unlocked);
                refreshActivePanel();
            }

            @Override
            public void onAuthenticationFailed() {
                super.onAuthenticationFailed();
                // Fail-open on fingerprint mismatch too
                isBiometricLocked = false;
                saveState();
                toast(R.string.toast_biometric_failed);
                refreshActivePanel();
            }
        });

        BiometricPrompt.PromptInfo promptInfo = new BiometricPrompt.PromptInfo.Builder()
                .setTitle(getString(R.string.biometric_unlock_title))
                .setSubtitle(getString(R.string.biometric_unlock_subtitle))
                .setNegativeButtonText(getString(R.string.cancel))
                .build();

        biometricPrompt.authenticate(promptInfo);
    }

    private void resumeTimer() {
        if (timerRunning) return;
        timerRunning = true;
        timerStart = System.currentTimeMillis();
        timer = new Timer();
        timer.scheduleAtFixedRate(new TimerTask() {
            @Override public void run() {
                runOnUiThread(() -> updateTimerDisplay());
            }
        }, 0, 1000);
        refreshActivePanel();
    }

    private void showReport() {
        pauseTimer();
        buildReport();
        if (reportCard != null && reportCard.getParent() != null) {
            ((ViewGroup) reportCard.getParent()).removeView(reportCard);
        }
        new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.session_report)
            .setView(reportCard)
            .setPositiveButton(R.string.btn_done, (d, w) -> {
                saveSessionToHistory();
                if (reportCard != null && reportCard.getParent() == null) {
                    content.addView(reportCard);
                }
            })
            .setNegativeButton(R.string.btn_back_to_calls, (d, w) -> {
                if (reportCard != null && reportCard.getParent() == null) {
                    content.addView(reportCard);
                }
            })
            .show();
    }

    private void saveSessionToHistory() {
        if (callQueue.isEmpty()) return;
        String label = new SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(new Date());
        HistorySession hs = new HistorySession(label);
        hs.items.addAll(callQueue);
        historyStore.save(hs);
        toast(R.string.toast_session_recalled);
    }

    private void buildReport() {
        int total = callQueue.size();
        int logged = 0;
        int answered = 0;
        int attempted = 0;
        for (QueueItem it : callQueue) {
            if (!"pending".equals(it.status)) logged++;
            if ("answered".equals(it.status)) answered++;
            if (!"pending".equals(it.status) && !"skipped".equals(it.status)) attempted++;
        }
        int rate = attempted > 0 ? (answered * 100 / attempted) : 0;

        // stat grid - use existing static cards
        TextView statTotal = statGrid.findViewById(R.id.stat_total);
        TextView statLogged = statGrid.findViewById(R.id.stat_logged);
        TextView statRate = statGrid.findViewById(R.id.stat_rate);
        if (statTotal != null) statTotal.setText(String.valueOf(total));
        if (statLogged != null) statLogged.setText(String.valueOf(logged));
        if (statRate != null) statRate.setText(rate + "%");

        // groups - build dynamic rows
        LinearLayout rg = reportGroups;
        rg.removeAllViews();
        rg.addView(makeGroupRow(getString(R.string.report_legend_answered), "answered", getColorOutcome("answered", false)));
        rg.addView(makeGroupRow(getString(R.string.report_legend_no_answer), "no-answer", getColorOutcome("no-answer", false)));
        rg.addView(makeGroupRow(getString(R.string.report_legend_voicemail), "voicemail", getColorOutcome("voicemail", false)));
        rg.addView(makeGroupRow(getString(R.string.report_legend_callback), "callback", getColorOutcome("callback", false)));
        rg.addView(makeGroupRow(getString(R.string.report_legend_skipped), "skipped", getColorOutcome("skipped", false)));
        rg.addView(makeGroupRow(getString(R.string.report_legend_pending), "pending", ContextCompat.getColor(this, RES_MUTED)));
    }

    private View makeGroupRow(String title, String statusKey, int color) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.HORIZONTAL);
        v.setPadding(dp(8), dp(8), dp(8), dp(8));
        v.setGravity(android.view.Gravity.CENTER_VERTICAL);

        View dot = new View(this);
        dot.setLayoutParams(new LinearLayout.LayoutParams(dp(12), dp(12)));
        dot.setBackgroundColor(color);

        TextView tv = new TextView(this);
        int count = 0;
        for (QueueItem it : callQueue) if (statusKey.equals(it.status)) count++;
        tv.setText(getString(R.string.report_group_count, title, count));
        tv.setTextSize(13);
        tv.setTextColor(ContextCompat.getColor(this, RES_TEXT_PRIMARY));
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tv.setPadding(dp(12), 0, 0, 0);

        v.addView(dot);
        v.addView(tv);
        return v;
    }

    private void refreshGroupsList() {
        List<SavedGroup> groups = groupStore.loadAll();
        groupsListView.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return groups.size(); }
            @Override public Object getItem(int pos) { return groups.get(pos); }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View v, ViewGroup parent) {
                if (v == null) v = new TextView(MainActivity.this);
                TextView tv = (TextView) v;
                SavedGroup g = groups.get(pos);
                tv.setText(getString(R.string.group_contacts_count, g.name, g.items.size()));
                tv.setTextSize(13);
                tv.setPadding(dp(12), dp(10), dp(12), dp(10));
                tv.setOnClickListener(clicked -> loadGroup(g));
                tv.setOnLongClickListener(lv -> {
                    new MaterialAlertDialogBuilder(MainActivity.this)
                            .setTitle(R.string.delete_group_ask)
                            .setMessage(getString(R.string.delete_group_message_template, g.name))
                            .setPositiveButton(R.string.btn_delete, (d, w) -> { groupStore.delete(g.name); refreshGroupsList(); })
                            .setNegativeButton(R.string.cancel, null)
                            .show();
                    return true;
                });
                return tv;
            }
        });
        groupsEmptyView.setVisibility(groups.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void refreshGroupsListTab() {
        refreshGroupsList();
    }

    private void loadGroup(SavedGroup g) {
        masterContacts.clear();
        selectedIds.clear();
        for (QueueItem it : g.items) {
            Contact c = new Contact(masterContacts.size(), it.name, it.phone);
            masterContacts.add(c);
            selectedIds.add(c.id);
        }
        generateQueue();
        refreshGroupsList();
        showTab(Tab.CALL);
    }

    private void saveCurrentQueueAsGroup() {
        String name = etGroupName.getText().toString().trim();
        if (name.isEmpty()) { toast(R.string.toast_enter_group_name); return; }
        SavedGroup g = new SavedGroup(name);
        g.items.addAll(callQueue);
        if (groupStore.save(g)) {
            etGroupName.setText("");
            refreshGroupsList();
            toast(R.string.toast_group_saved);
        } else {
            toast(R.string.toast_group_exists);
        }
    }

    private void addManualNumber() {
        String name = etManualName.getText().toString().trim();
        String phone = etManualPhone.getText().toString().trim();
        if (phone.isEmpty()) { toast(R.string.toast_enter_phone); return; }
        phone = sanitizePhone(phone);
        if (countDigits(phone) < 7 || countDigits(phone) > 15) { toast(R.string.toast_invalid_phone); return; }
        boolean dup = false;
        for (QueueItem it : callQueue) if (it.phone.equals(phone)) { dup = true; break; }
        if (dup) { toast(R.string.toast_duplicate_number); return; }
        QueueItem item = new QueueItem(name.isEmpty() ? getString(R.string.name_label) : name, phone);
        callQueue.add(item);
        if (currentIndex == -1) currentIndex = callQueue.size() - 1;
        etManualName.setText(""); etManualPhone.setText("");
        refreshActivePanel();
        refreshQueueList();
        saveState();
    }

    // ---------- History Tab ----------
    private void refreshHistoryList() {
        List<HistorySession> sessions = historyStore.loadAll();
        historyListView.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return sessions.size(); }
            @Override public Object getItem(int pos) { return sessions.get(pos); }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View v, ViewGroup parent) {
                if (v == null) {
                    v = LayoutInflater.from(MainActivity.this).inflate(android.R.layout.simple_list_item_2, parent, false);
                }
                TextView tv1 = v.findViewById(android.R.id.text1);
                TextView tv2 = v.findViewById(android.R.id.text2);
                HistorySession hs = sessions.get(pos);
                tv1.setText(hs.label);
                tv2.setText(getString(R.string.history_session_meta, new SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault()).format(new Date(hs.timestamp)), hs.items.size()));
                v.setOnClickListener(clicked -> showHistorySessionOptions(hs));
                return v;
            }
        });
        historyEmptyView.setVisibility(sessions.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void showHistorySessionOptions(HistorySession hs) {
        new MaterialAlertDialogBuilder(this)
            .setTitle(hs.label)
            .setItems(new String[]{getString(R.string.history_recall), getString(R.string.history_rename), getString(R.string.history_delete)}, (d, which) -> {
                switch (which) {
                    case 0: recallHistorySession(hs); break;
                    case 1: renameHistorySession(hs); break;
                    case 2: deleteHistorySession(hs); break;
                }
            })
            .show();
    }

    private void recallHistorySession(HistorySession hs) {
        callQueue.clear();
        callQueue.addAll(hs.items);
        currentIndex = 0;
        undoHistory.clear();
        elapsedBeforePause = 0;
        timerRunning = false;
        if (timer != null) { timer.cancel(); timer = null; }
        showTab(Tab.CALL);
        refreshActivePanel();
        startTimer();
        saveState();
        toast(R.string.toast_session_recalled);
    }

    private void renameHistorySession(HistorySession hs) {
        final EditText input = new EditText(this);
        input.setText(hs.label);
        new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.rename_session)
            .setView(input)
            .setPositiveButton(R.string.save, (d, w) -> {
                String newLabel = input.getText().toString().trim();
                if (!newLabel.isEmpty()) {
                    hs.label = newLabel;
                    historyStore.save(hs);
                    refreshHistoryList();
                    toast(R.string.toast_session_renamed);
                }
            })
            .setNegativeButton(R.string.cancel, null)
            .show();
    }

    private void deleteHistorySession(HistorySession hs) {
        new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.delete_session_ask)
            .setMessage(R.string.delete_session_body)
            .setPositiveButton(R.string.btn_delete, (d, w) -> {
                historyStore.delete(hs.id);
                refreshHistoryList();
                toast(R.string.toast_session_deleted);
            })
            .setNegativeButton(R.string.cancel, null)
            .show();
    }

    private String sanitizePhone(String raw) {
        if (raw == null) return "";
        boolean plus = raw.startsWith("+");
        String digits = raw.replaceAll("\\D", "");
        return (plus ? "+" : "") + digits;
    }

    private int countDigits(String s) {
        int c = 0;
        for (char ch : s.toCharArray()) if (Character.isDigit(ch)) c++;
        return c;
    }

    private void copyReport() {
        String text = generateReportText();
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(android.content.ClipData.newPlainText(getString(R.string.app_name), text));
        toast(R.string.toast_report_copied);
    }

    private void sendWhatsApp() {
        String text = generateReportText();
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, text);
        i.setPackage("com.whatsapp");
        try {
            startActivity(i);
        } catch (android.content.ActivityNotFoundException e) {
            Intent i2 = new Intent(Intent.ACTION_SEND);
            i2.setType("text/plain");
            i2.putExtra(Intent.EXTRA_TEXT, text);
            startActivity(Intent.createChooser(i2, getString(R.string.share_report)));
        }
    }

    private void downloadReport(String format) {
        String text = "csv".equals(format) ? generateReportCSV() : generateReportText();
        String filename = "call-session-report." + format;
        File dir = getExternalFilesDir(null);
        if (dir == null) dir = getFilesDir();
        if (!dir.exists()) dir.mkdirs();
        File f = new File(dir, filename);
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(text.getBytes());
        } catch (Exception e) {
            toast(R.string.toast_write_failed);
            return;
        }
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("csv".equals(format) ? "text/csv" : "text/plain");
        share.putExtra(Intent.EXTRA_STREAM, androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".provider", f));
        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(share, getString(R.string.save_report)));
    }

    private String generateReportText() {
        StringBuilder sb = new StringBuilder();
        sb.append(getString(R.string.report_header)).append("\n\n");
        for (String key : new String[]{"answered", "no-answer", "voicemail", "callback", "skipped", "pending"}) {
            List<QueueItem> list = new ArrayList<>();
            for (QueueItem it : callQueue) if (key.equals(it.status)) list.add(it);
            sb.append(cap(key)).append(" (").append(list.size()).append("):\n");
            for (QueueItem it : list) {
                sb.append("• ").append(it.name).append(" — ").append(it.phone);
                if (it.note != null && !it.note.isEmpty()) sb.append("  [").append(it.note).append("]");
                sb.append("\n");
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    private String generateReportCSV() {
        StringBuilder sb = new StringBuilder("Name,Phone,Outcome,Notes\n");
        for (QueueItem it : callQueue) {
            sb.append(csv(it.name)).append(',').append(csv(it.phone)).append(',').append(csv(it.status)).append(',').append(csv(it.note)).append('\n');
        }
        return sb.toString();
    }

    private String cap(String s) { return s.substring(0, 1).toUpperCase() + s.substring(1).replace("-", " "); }

    private String csv(String s) {
        if (s == null) return "";
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    private void confirmNewSession() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.new_session_ask)
                .setMessage(R.string.new_session_confirm)
                .setPositiveButton(R.string.btn_yes, (d, w) -> resetApp())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void resetApp() {
        pauseTimer();
        sessionStore.clear();
        // Keep groups and history
        finish();
        startActivity(new Intent(this, MainActivity.class));
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        if (currentTab == Tab.QUEUE) {
            MenuInflater inflater = getMenuInflater();
            inflater.inflate(R.menu.queue_menu, menu);
            return true;
        }
        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_clear_queue) {
            confirmClearQueue();
            return true;
        } else if (id == R.id.action_save_group) {
            showSaveGroupDialog();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        super.onPrepareOptionsMenu(menu);
        MenuItem clearItem = menu.findItem(R.id.action_clear_queue);
        MenuItem saveItem = menu.findItem(R.id.action_save_group);
        if (clearItem != null) clearItem.setVisible(currentTab == Tab.QUEUE && !callQueue.isEmpty());
        if (saveItem != null) saveItem.setVisible(currentTab == Tab.QUEUE && !callQueue.isEmpty());
        return true;
    }

    private void confirmClearQueue() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.clear_queue)
                .setMessage(R.string.clear_queue_confirm)
                .setPositiveButton(R.string.clear, (dialog, which) -> clearQueue())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void clearQueue() {
        interruptAutoDialTimers();
        callQueue.clear();
        currentIndex = -1;
        undoHistory.clear();
        autoDialState = AutoDialState.IDLE;
        refreshQueueList();
        refreshActivePanel();
        refreshGroupsList();
        saveState();
        toast(getString(R.string.queue_cleared));
    }

    private void showQueueItemMenu(int position) {
        QueueItem item = callQueue.get(position);
        String[] options;
        if ("pending".equals(item.status)) {
            options = new String[]{getString(R.string.queue_move_top), getString(R.string.queue_remove), getString(R.string.queue_view_details)};
        } else {
            options = new String[]{getString(R.string.queue_view_details), getString(R.string.queue_undo_outcome)};
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(item.name)
                .setItems(options, (dialog, which) -> {
                    if ("pending".equals(item.status)) {
                        if (which == 0) {
                            // Move to top
                            moveQueueItem(position, 0);
                        } else if (which == 1) {
                            // Remove from queue
                            removeQueueItem(position);
                        } else if (which == 2) {
                            // View details
                            showContactDetails(item);
                        }
                    } else {
                        if (which == 0) {
                            // View details
                            showContactDetails(item);
                        } else if (which == 1) {
                            // Undo outcome
                            undoLast();
                        }
                    }
                })
                .show();
    }

    private void moveQueueItem(int fromPosition, int toPosition) {
        if (fromPosition < 0 || fromPosition >= callQueue.size() || toPosition < 0 || toPosition >= callQueue.size()) return;
        // Reordering mid-auto-dial would make a pending countdown dial the wrong item.
        interruptAutoDialTimers();
        QueueItem item = callQueue.remove(fromPosition);
        callQueue.add(toPosition, item);

        // Adjust currentIndex if needed
        if (currentIndex == fromPosition) {
            currentIndex = toPosition;
        } else if (fromPosition < currentIndex && toPosition >= currentIndex) {
            currentIndex--;
        } else if (fromPosition > currentIndex && toPosition <= currentIndex) {
            currentIndex++;
        }

        refreshQueueList();
        saveState();
    }

    private void removeQueueItem(int position) {
        if (position < 0 || position >= callQueue.size()) return;

        // Removing an item mid-auto-dial shifts every later index; a pending
        // countdown would otherwise fire placeNextCall() on the wrong entry.
        interruptAutoDialTimers();

        QueueItem item = callQueue.remove(position);

        // Adjust currentIndex if needed
        if (currentIndex == position) {
            currentIndex = -1;
        } else if (currentIndex > position) {
            currentIndex--;
        }

        // Capture old index before removal shifts later entries
        int removedAt = position;
        SessionStore.UndoEntry undoEntry = new SessionStore.UndoEntry();
        undoEntry.index = removedAt;
        undoEntry.previousStatus = item.status;
        undoEntry.previousNote = item.note;
        undoEntry.type = "REMOVE";
        undoHistory.add(undoEntry);
        refreshQueueList();
        refreshActivePanel();
        saveState();
        toast(getString(R.string.queue_item_removed, item.name));
    }

    private void showContactDetails(QueueItem item) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(item.name)
                .setMessage(getString(R.string.details_phone) + ": " + item.phone + "\n" + getString(R.string.details_status) + ": " + item.status + (item.note != null && !item.note.isEmpty() ? "\n" + getString(R.string.details_note) + ": " + item.note : ""))
                .setPositiveButton(R.string.copy, (dialog, which) -> {
                    android.content.ClipboardManager clipboard = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText(getString(R.string.app_name), item.phone));
                    toast(R.string.toast_contact_details_copied);
                })
                .setNegativeButton(android.R.string.ok, null)
                .show();
    }

    private void showSaveGroupDialog() {
        if (callQueue.isEmpty()) { toast(R.string.toast_nothing_to_save); return; }
        android.widget.EditText input = new android.widget.EditText(this);
        input.setHint(R.string.save_group_name);
        input.setSingleLine(true);
        android.widget.LinearLayout wrap = new android.widget.LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        wrap.setPadding(60, 24, 60, 12);
        new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.save_group)
                .setMessage(R.string.save_group_body)
                .setView(wrap)
                .setPositiveButton(R.string.save, (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) { toast(R.string.toast_enter_group_name); return; }
                    SavedGroup g = new SavedGroup(name);
                    g.items.addAll(callQueue);
                    if (groupStore.save(g)) {
                        toast(R.string.toast_group_saved);
                    } else {
                        toast(R.string.toast_group_exists);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ========== AUTO-DIAL STATE MACHINE ==========

    /** Start auto-dial from the beginning of the queue */
    private void startAutoDial() {
        if (callQueue.isEmpty()) {
            toast(R.string.toast_queue_empty);
            return;
        }

        // Find first pending item
        int firstPending = findNextPending(-1);
        if (firstPending < 0) {
            toast(R.string.toast_no_pending_calls);
            return;
        }

        // Check CALL_PHONE permission
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CALL_PHONE}, PERM_CALL_PHONE);
            return;
        }

        autoDialState = AutoDialState.READY;
        currentIndex = firstPending;
        elapsedBeforePause = 0;
        timerRunning = false;
        if (timer != null) { timer.cancel(); timer = null; }

        refreshActivePanel();
        placeNextCall();
    }

    /** Place the call at currentIndex */
    private void placeNextCall() {
        // Check biometric lock before placing call
        if (isBiometricLocked) {
            unlockSessionWithBiometric();
            return;
        }

        if (currentIndex < 0 || currentIndex >= callQueue.size()) {
            autoDialState = AutoDialState.COMPLETED;
            refreshActivePanel();
            toast(R.string.toast_all_completed);
            return;
        }

        QueueItem item = callQueue.get(currentIndex);
        if (!"pending".equals(item.status)) {
            // Skip non-pending items
            currentIndex = findNextPending(currentIndex);
            placeNextCall();
            return;
        }

        autoDialState = AutoDialState.DIALING;
        String phone = item.phone;
        Intent intent = new Intent(Intent.ACTION_CALL);
        intent.setData(Uri.parse("tel:" + Uri.encode(phone)));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);

        // Start call timer when dialing
        startTimer();
        autoDialState = AutoDialState.CALL_ACTIVE;
        refreshActivePanel();
    }

    /** Called when the current call ends (user logs outcome) */
    private void handleCallEnded() {
        if (autoDialState == AutoDialState.CALL_ACTIVE
            || autoDialState == AutoDialState.CALL_ENDED
            || autoDialState == AutoDialState.DIALING) {
            autoDialState = AutoDialState.AWAITING_OUTCOME;
            pauseTimer();
            refreshActivePanel();
        }
    }

    /** Start countdown to next call */
    private void startCountdown() {
        if (autoDialState != AutoDialState.AWAITING_OUTCOME) return;

        countdownSeconds = DEFAULT_COUNTDOWN_SECONDS;
        autoDialState = AutoDialState.COUNTDOWN;

        if (countdownTimer != null) {
            countdownTimer.cancel();
        }
        countdownTimer = new Timer();
        countdownTimer.scheduleAtFixedRate(new TimerTask() {
            @Override
            public void run() {
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return; // activity gone (recents kill)
                    countdownSeconds--;
                    refreshActivePanel(); // Update countdown display
                    if (countdownSeconds <= 0) {
                        cancelCountdown();
                        placeNextCall();
                    }
                });
            }
        }, 0, 1000);

        refreshActivePanel();
    }

    /** Cancel the countdown timer */
    private void cancelCountdown() {
        if (countdownTimer != null) {
            countdownTimer.cancel();
            countdownTimer = null;
        }
    }

    /**
     * Safely interrupt any in-flight auto-dial timers. Call this whenever the queue is
     * structurally mutated (clear, remove, reorder) so a pending countdown never fires
     * placeNextCall() on a drifted index and causes an overlapping or misplaced call.
     */
    private void interruptAutoDialTimers() {
        cancelCountdown();
        if (timerRunning) pauseTimer();
        if (isAutoDialRunning()) {
            autoDialState = AutoDialState.PAUSED;
        }
    }

    /** Pause auto-dial (preserves state) */
    private void pauseAutoDial() {
        cancelCountdown();
        pauseTimer();
        autoDialState = AutoDialState.PAUSED;
        refreshActivePanel();
    }

    /** Resume auto-dial from paused state */
    private void resumeAutoDial() {
        if (autoDialState != AutoDialState.PAUSED) return;

        // Check if we were awaiting outcome
        if (currentIndex >= 0 && currentIndex < callQueue.size()) {
            QueueItem item = callQueue.get(currentIndex);
            if (!"pending".equals(item.status)) {
                // Outcome already logged, start countdown to next
                startCountdown();
                return;
            } else if (autoDialState == AutoDialState.PAUSED) {
                // Was in middle of a call, resume timer
                resumeTimer();
                autoDialState = AutoDialState.CALL_ACTIVE;
                refreshActivePanel();
                return;
            }
        }
        startCountdown();
    }

    /** Stop auto-dial completely */
    private void stopAutoDial() {
        cancelCountdown();
        pauseTimer();
        autoDialState = AutoDialState.STOPPED;
        currentIndex = -1;
        refreshActivePanel();
        toast(R.string.toast_auto_dial_stopped);
    }

    /** Check if auto-dial is running (not idle/stopped/completed) */
    private boolean isAutoDialRunning() {
        return autoDialState != AutoDialState.IDLE
            && autoDialState != AutoDialState.STOPPED
            && autoDialState != AutoDialState.COMPLETED;
    }

    private void saveState() {
        sessionStore.save(callQueue, currentIndex, elapsedBeforePause, undoHistory, isBiometricLocked);
    }

    private void restoreSession() {
        SessionStore.Saved s = sessionStore.load();
        if (s == null || s.queue.isEmpty()) return;
        runOnUiThread(() -> new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.resume_session_ask)
                .setMessage(R.string.resume_session_body)
                .setPositiveButton(R.string.btn_resume, (d, w) -> confirmRestoreSession(s))
                .setNegativeButton(R.string.btn_start_fresh, (d, w) -> {
                    sessionStore.clear();
                    showTab(Tab.CHATS);
                })
                .setNeutralButton(android.R.string.cancel, null)
                .show());
    }

    private void confirmRestoreSession(SessionStore.Saved s) {
        callQueue.clear();
        callQueue.addAll(s.queue);
        // A restored index can exceed the restored queue (e.g. queue mutated after
        // saving) — clamp so no downstream get(index) overflows.
        if (s.currentIndex >= s.queue.size()) s.currentIndex = -1;
        currentIndex = s.currentIndex;
        elapsedBeforePause = s.elapsedBeforePause;
        // Biometric lock must be re-established after cold start for security
        isBiometricLocked = false;
        undoHistory.clear();
        undoHistory.addAll(s.history);
        if (currentIndex >= 0) showTab(Tab.CALL);
        refreshActivePanel();
        refreshGroupsList();
        saveState();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private void toast(int resId) {
        Toast.makeText(this, getString(resId), Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        _maybeRegisterTelephony();
    }

    @Override
    protected void onPause() {
        super.onPause();
        unregisterTelephonyListener();
        // Do NOT interrupt timers while a live call is in progress — the OS will
        // return us to the app when the call ends and the telephony listener fires.
        if (isAutoDialRunning() && autoDialState != AutoDialState.DIALING
                && autoDialState != AutoDialState.CALL_ACTIVE) {
            interruptAutoDialTimers();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Guard against interrupting during a live call; onDestroy still cleans up.
        if (isAutoDialRunning() && autoDialState != AutoDialState.DIALING
                && autoDialState != AutoDialState.CALL_ACTIVE) {
            interruptAutoDialTimers();
        }
    }

    @Override
    protected void onDestroy() {
        // Cancel timers BEFORE super.onDestroy(): their pending tasks post to the UI
        // thread and must not fire into a half-destroyed activity (the "crash when
        // the app is kept on recents then re-created" path).
        cancelCountdown();
        if (timerRunning) {
            timer.cancel();
            timer = null;
            timerRunning = false;
        }
        contactPickerDialog = null;
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int code, @NonNull String[] perms, @NonNull int[] grants) {
        super.onRequestPermissionsResult(code, perms, grants);
        if (code == PERM_READ_CONTACTS && grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
            openContactMultiSelect();
        } else if (code == PERM_CALL_PHONE && grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
            autoDialCurrent(); // permission just granted — place the call
        } else if (code == PERM_READ_PHONE_STATE && grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
            _telephonyRegistered = false;
            registerTelephonyListener();
        }
    }

    // ========== TELEPHONY (Call-End Detection) ==========

    /** Called from onCreate after permissions are known; requests READ_PHONE_STATE if needed. */
    private void _deferredRegisterTelephonyIfNeeded() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE)
                == PackageManager.PERMISSION_GRANTED) {
            _telephonyRegistered = false;
            registerTelephonyListener();
        } else {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.READ_PHONE_STATE},
                    PERM_READ_PHONE_STATE);
        }
    }

    /** One-shot registration in onResume; safely skips if already registered or permission denied. */
    private void _maybeRegisterTelephony() {
        if (_telephonyRegistered) return;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE)
                != PackageManager.PERMISSION_GRANTED) {
            // Permission denied at runtime (possibly permanently). Show a toast once.
            // We avoid repeated dialogs by only requesting in onCreate via _deferredRegister*.
            return;
        }
        try {
            unregisterTelephonyListener(); // idempotent guard
            registerTelephonyListener();
            _telephonyRegistered = true;
        } catch (SecurityException e) {
            // Permission revoked between check and request — gracefully skip.
        }
    }

    @SuppressWarnings("deprecation")
    private void registerTelephonyListener() {
        telephonyManager = (TelephonyManager) getSystemService(TELEPHONY_SERVICE);
        if (telephonyManager == null) return;
        try {
            // Use PhoneStateListener on all supported API levels (26+).
            // READ_PHONE_STATE is requested before this point; SecurityException is caught below.
            phoneStateListener = new PhoneStateListener() {
                @Override
                public void onCallStateChanged(int state, String phoneNumber) {
                    if (state == TelephonyManager.CALL_STATE_IDLE) {
                        onCallEndedByTelephony();
                    }
                }
            };
            telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_CALL_STATE);
            _telephonyRegistered = true;
        } catch (SecurityException e) {
            // Permission was denied at runtime — fall back gracefully.
            _telephonyRegistered = false;
            toast(R.string.phone_state_denied_msg);
        }
    }

    @SuppressWarnings("deprecation")
    private void unregisterTelephonyListener() {
        if (telephonyManager == null || phoneStateListener == null) return;
        try {
            telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_NONE);
        } catch (SecurityException ignored) {
            // Listener may have already been unregistered or permission revoked.
        }
        phoneStateListener = null;
        _telephonyRegistered = false;
    }

    private void onCallEndedByTelephony() {
        runOnUiThread(() -> {
            if (autoDialState == AutoDialState.DIALING || autoDialState == AutoDialState.CALL_ACTIVE) {
                handleCallEnded();
            }
        });
    }

    // ========== CALL-END DETECTION ==========
}