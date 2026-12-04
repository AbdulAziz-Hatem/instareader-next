package com.instareader.next.ui.strings

import androidx.compose.runtime.staticCompositionLocalOf

data class TutorialSection(
    val title: String,
    val body: String
)

interface CommonStrings {
    val appName: String
    val myAudiobooks: String
    val searchAudiobooks: String
    val clearSearch: String
    val menu: String
    val close: String
    val emptyLibrary: String
    val createNewAudiobook: String
    val uploadFiles: String
    val takePhoto: String
    val readWebUrl: String
    val readText: String
    val moreOptions: String
    val openBookAction: (String) -> String
    val shareAudiobook: String
    val downloadAudiobook: String
    val deleteAudiobook: String
    val deleteAudiobookConfirm: (String) -> String
    val renameAudiobook: String
    val bookTitleLabel: String
    val resumePendingPages: String
    val resumePendingConfirm: (String) -> String
    val yes: String
    val no: String
    val cancel: String
    val ok: String
    val save: String
    val submit: String
    val done: String
    val back: String
    val delete: String
    val discard: String
    val helpSection: String
    val generalSection: String
    val howToUseApp: String
    val preferences: String
    val ttsAndVoiceSettings: String
    val changeAppLanguage: String
    val ocrSettings: String
    val aboutAndContact: String
    val aboutContent: String
    val privacyAssurance: String
    val openGithubRepo: String
    val shareAppAction: String
    val shareAppMessage: String
    val reportBugAction: String
    val configureOcrNow: String
    val selectAppLanguage: String
    val arabic: String
    val english: String
    val switchOn: String
    val switchOff: String
    val selectedState: String
    val selectAction: String
    val searchHintPlaceholder: String
    val darkTheme: String
    val readWithTalkback: String
    val readWithTalkbackDesc: String
    val readOnScreenOff: String
    val readAutomatically: String
    val volumeKeySeek: String
    val volumeKeySeekDesc: String
    val processingSound: String
    val pageVoiceUpdate: String
    val pageTurnSound: String
    val processCompleteSound: String
}

data class CommonStringsData(
    override val appName: String,
    override val myAudiobooks: String,
    override val searchAudiobooks: String,
    override val clearSearch: String,
    override val menu: String,
    override val close: String,
    override val emptyLibrary: String,
    override val createNewAudiobook: String,
    override val uploadFiles: String,
    override val takePhoto: String,
    override val readWebUrl: String,
    override val readText: String,
    override val moreOptions: String,
    override val openBookAction: (String) -> String,
    override val shareAudiobook: String,
    override val downloadAudiobook: String,
    override val deleteAudiobook: String,
    override val deleteAudiobookConfirm: (String) -> String,
    override val renameAudiobook: String,
    override val bookTitleLabel: String,
    override val resumePendingPages: String,
    override val resumePendingConfirm: (String) -> String,
    override val yes: String,
    override val no: String,
    override val cancel: String,
    override val ok: String,
    override val save: String,
    override val submit: String,
    override val done: String,
    override val back: String,
    override val delete: String,
    override val discard: String,
    override val helpSection: String,
    override val generalSection: String,
    override val howToUseApp: String,
    override val preferences: String,
    override val ttsAndVoiceSettings: String,
    override val changeAppLanguage: String,
    override val ocrSettings: String,
    override val aboutAndContact: String,
    override val aboutContent: String,
    override val privacyAssurance: String,
    override val openGithubRepo: String,
    override val shareAppAction: String,
    override val shareAppMessage: String,
    override val reportBugAction: String,
    override val configureOcrNow: String,
    override val selectAppLanguage: String,
    override val arabic: String,
    override val english: String,
    override val switchOn: String,
    override val switchOff: String,
    override val selectedState: String,
    override val selectAction: String,
    override val searchHintPlaceholder: String,
    override val darkTheme: String,
    override val readWithTalkback: String,
    override val readWithTalkbackDesc: String,
    override val readOnScreenOff: String,
    override val readAutomatically: String,
    override val volumeKeySeek: String,
    override val volumeKeySeekDesc: String,
    override val processingSound: String,
    override val pageVoiceUpdate: String,
    override val pageTurnSound: String,
    override val processCompleteSound: String
) : CommonStrings

interface AiStrings {
    val aiProviderLabel: String
    val aiModelLabel: String
    val addAiProvider: String
    val editAiProvider: String
    val deleteAiProviderConfirm: String
    val providerTypeLabel: String
    val providerPresetLabel: String
    val providerNameLabel: String
    val baseUrlLabel: String
    val apiKeyLabel: String
    val allowLocalHttpLabel: String
    val allowLocalHttpDesc: String
    val fetchModelsAction: String
    val fetchingModelsProgress: String
    val modelsCountLabel: (Int) -> String
    val modelsFetchSuccess: (Int) -> String
    val modelsFetchEmpty: String
    val manualModelFallback: String
    val noProvidersConfigured: String
    val visionSupportedBadge: String
    val providerSavedMsg: String
    val ocrKeyMissingNotice: String
    val ocrErrorBannerPrefix: (String) -> String
}

data class AiStringsData(
    override val aiProviderLabel: String,
    override val aiModelLabel: String,
    override val addAiProvider: String,
    override val editAiProvider: String,
    override val deleteAiProviderConfirm: String,
    override val providerTypeLabel: String,
    override val providerPresetLabel: String,
    override val providerNameLabel: String,
    override val baseUrlLabel: String,
    override val apiKeyLabel: String,
    override val allowLocalHttpLabel: String,
    override val allowLocalHttpDesc: String,
    override val fetchModelsAction: String,
    override val fetchingModelsProgress: String,
    override val modelsCountLabel: (Int) -> String,
    override val modelsFetchSuccess: (Int) -> String,
    override val modelsFetchEmpty: String,
    override val manualModelFallback: String,
    override val noProvidersConfigured: String,
    override val visionSupportedBadge: String,
    override val providerSavedMsg: String,
    override val ocrKeyMissingNotice: String,
    override val ocrErrorBannerPrefix: (String) -> String
) : AiStrings

interface IngestionStrings {
    val choosePages: String
    val fromPage: String
    val toPage: String
    val totalPagesLabel: (Int) -> String
    val includePageNumber: String
    val invalidPageRange: String
    val enterPdfPassword: String
    val passwordFieldLabel: String
    val wrongPassword: String
    val enterWebUrl: String
    val invalidUrl: String
    val enterOrPasteText: String
    val paste: String
    val clipboardDetectedHint: String
    val emptyInput: String
    val addPhotosTitle: String
    val captureFromCamera: String
    val pickFromGallery: String
    val processPhotos: String
    val takePhotoTip: String
    val deleteImage: String
    val cropPhoto: String
    val rotateLeft: String
    val rotateRight: String
    val resetTransform: String
    val cropTrimMargins: String
    val cropLeft: String
    val cropRight: String
    val cropTop: String
    val cropBottom: String
    val applyChanges: String
    val photoCountLabel: (Int) -> String
}

data class IngestionStringsData(
    override val choosePages: String,
    override val fromPage: String,
    override val toPage: String,
    override val totalPagesLabel: (Int) -> String,
    override val includePageNumber: String,
    override val invalidPageRange: String,
    override val enterPdfPassword: String,
    override val passwordFieldLabel: String,
    override val wrongPassword: String,
    override val enterWebUrl: String,
    override val invalidUrl: String,
    override val enterOrPasteText: String,
    override val paste: String,
    override val clipboardDetectedHint: String,
    override val emptyInput: String,
    override val addPhotosTitle: String,
    override val captureFromCamera: String,
    override val pickFromGallery: String,
    override val processPhotos: String,
    override val takePhotoTip: String,
    override val deleteImage: String,
    override val cropPhoto: String,
    override val rotateLeft: String,
    override val rotateRight: String,
    override val resetTransform: String,
    override val cropTrimMargins: String,
    override val cropLeft: String,
    override val cropRight: String,
    override val cropTop: String,
    override val cropBottom: String,
    override val applyChanges: String,
    override val photoCountLabel: (Int) -> String
) : IngestionStrings

interface ReaderStrings {
    val creatingAudiobook: String
    val processingPageProgress: (Int, Int) -> String
    val exportingAudioProgress: (Int, Int) -> String
    val pageOfTotal: (Int, Int) -> String
    val play: String
    val pause: String
    val replay: String
    val previous: String
    val next: String
    val rewind10s: String
    val forward10s: String
    val goToPage: String
    val enterPageNumber: String
    val audiobookCompleted: String
    val restart: String
    val avoidTalkbackExportNote: String
    val partialExportWarning: String
    val completePendingFirst: String
    val continueCurrentPages: String
    val audiobookStatsIncomplete: String
    val exitProcessingConfirm: String
    val tools: String
    val settings: String
    val quickBookmarkAction: String
    val activeUnitBadge: String
    val navModeTitle: String
    val pageNavMode: String
    val paraNavMode: String
    val wordNavMode: String
    val wordSpellingNavMode: String
    val setAudiobookLanguage: String
    val detectAutomatically: String
    val audioSpeed: String
    val audioPitch: String
    val fontSize: String
    val sleepTimerTitle: String
    val sleepTimerOff: String
    val sleepTimerMinutes: (Int) -> String
    val sleepTimerRemaining: (String) -> String
    val sleepTimerExpired: String
    val talkbackPageTextLabel: String
    val talkbackNavDisabledMsg: String
    val pageBlankMessage: String
    val ttsUnavailableMsg: String
    val recordingFailedShort: String
}

data class ReaderStringsData(
    override val creatingAudiobook: String,
    override val processingPageProgress: (Int, Int) -> String,
    override val exportingAudioProgress: (Int, Int) -> String,
    override val pageOfTotal: (Int, Int) -> String,
    override val play: String,
    override val pause: String,
    override val replay: String,
    override val previous: String,
    override val next: String,
    override val rewind10s: String,
    override val forward10s: String,
    override val goToPage: String,
    override val enterPageNumber: String,
    override val audiobookCompleted: String,
    override val restart: String,
    override val avoidTalkbackExportNote: String,
    override val partialExportWarning: String,
    override val completePendingFirst: String,
    override val continueCurrentPages: String,
    override val audiobookStatsIncomplete: String,
    override val exitProcessingConfirm: String,
    override val tools: String,
    override val settings: String,
    override val quickBookmarkAction: String,
    override val activeUnitBadge: String,
    override val navModeTitle: String,
    override val pageNavMode: String,
    override val paraNavMode: String,
    override val wordNavMode: String,
    override val wordSpellingNavMode: String,
    override val setAudiobookLanguage: String,
    override val detectAutomatically: String,
    override val audioSpeed: String,
    override val audioPitch: String,
    override val fontSize: String,
    override val sleepTimerTitle: String,
    override val sleepTimerOff: String,
    override val sleepTimerMinutes: (Int) -> String,
    override val sleepTimerRemaining: (String) -> String,
    override val sleepTimerExpired: String,
    override val talkbackPageTextLabel: String,
    override val talkbackNavDisabledMsg: String,
    override val pageBlankMessage: String,
    override val ttsUnavailableMsg: String,
    override val recordingFailedShort: String
) : ReaderStrings

interface ToolsStrings {
    val share: String
    val download: String
    val formatZip: String
    val formatAudio: String
    val formatText: String
    val shareTextTypeTitle: String
    val sharePlainText: String
    val shareTextFile: String
    val formatDocx: String
    val formatEpub: String
    val formatPdf: String
    val notes: String
    val textNotes: String
    val voiceNotes: String
    val textNotesHint: String
    val recordVoice: String
    val stopRecording: String
    val recordingTimerLabel: (String) -> String
    val reviewVoiceRecordingTitle: String
    val previewRecording: String
    val stopPreview: String
    val enterVoiceNoteName: String
    val renameVoiceNote: String
    val voiceNoteExists: String
    val voiceNotesEmpty: String
    val confirmDeleteVoiceNote: String
    val playVoiceNoteAction: (String) -> String
    val stopVoiceNoteAction: (String) -> String
    val bookmarks: String
    val addBookmark: String
    val viewBookmarks: String
    val bookmarkSaved: String
    val bookmarksEmpty: String
    val confirmDeleteBookmark: String
    val searchText: String
    val enterSearchText: String
    val search: String
    val noSearchMatches: String
    val trackReading: String
    val bookStatsHeader: String
    val pageStatsHeader: String
    val totalReadingTime: String
    val timeRemaining: String
    val totalWords: String
    val currentWord: String
    val totalParagraphs: String
    val currentParagraph: String
    val translate: String
    val translateFrom: String
    val translateTo: String
    val translatingWait: String
    val translateInternetHint: String
    val editCurrentPage: String
    val pageEditorFieldLabel: String
    val unsavedChangesMsg: String
    val copyAudiobookText: String
    val textCopied: String
    val skipText: String
    val addSkipText: String
    val skipTextHint: String
    val regexRuleLabel: String
    val regexRuleDesc: String
    val skipPatternEmptyError: String
    val copyFromCurrentPage: String
    val tapLineToInsert: String
    val skipTextEmpty: String
    val confirmDeleteSkip: String
}

data class ToolsStringsData(
    override val share: String,
    override val download: String,
    override val formatZip: String,
    override val formatAudio: String,
    override val formatText: String,
    override val shareTextTypeTitle: String,
    override val sharePlainText: String,
    override val shareTextFile: String,
    override val formatDocx: String,
    override val formatEpub: String,
    override val formatPdf: String,
    override val notes: String,
    override val textNotes: String,
    override val voiceNotes: String,
    override val textNotesHint: String,
    override val recordVoice: String,
    override val stopRecording: String,
    override val recordingTimerLabel: (String) -> String,
    override val reviewVoiceRecordingTitle: String,
    override val previewRecording: String,
    override val stopPreview: String,
    override val enterVoiceNoteName: String,
    override val renameVoiceNote: String,
    override val voiceNoteExists: String,
    override val voiceNotesEmpty: String,
    override val confirmDeleteVoiceNote: String,
    override val playVoiceNoteAction: (String) -> String,
    override val stopVoiceNoteAction: (String) -> String,
    override val bookmarks: String,
    override val addBookmark: String,
    override val viewBookmarks: String,
    override val bookmarkSaved: String,
    override val bookmarksEmpty: String,
    override val confirmDeleteBookmark: String,
    override val searchText: String,
    override val enterSearchText: String,
    override val search: String,
    override val noSearchMatches: String,
    override val trackReading: String,
    override val bookStatsHeader: String,
    override val pageStatsHeader: String,
    override val totalReadingTime: String,
    override val timeRemaining: String,
    override val totalWords: String,
    override val currentWord: String,
    override val totalParagraphs: String,
    override val currentParagraph: String,
    override val translate: String,
    override val translateFrom: String,
    override val translateTo: String,
    override val translatingWait: String,
    override val translateInternetHint: String,
    override val editCurrentPage: String,
    override val pageEditorFieldLabel: String,
    override val unsavedChangesMsg: String,
    override val copyAudiobookText: String,
    override val textCopied: String,
    override val skipText: String,
    override val addSkipText: String,
    override val skipTextHint: String,
    override val regexRuleLabel: String,
    override val regexRuleDesc: String,
    override val skipPatternEmptyError: String,
    override val copyFromCurrentPage: String,
    override val tapLineToInsert: String,
    override val skipTextEmpty: String,
    override val confirmDeleteSkip: String
) : ToolsStrings

interface TtsVoiceStrings {
    val configuredLanguagesHeader: String
    val resetLanguageVoice: String
    val systemDefaultBadge: String
    val defaultFallbackHint: String
    val voiceResetToast: String
    val selectLanguage: String
    val searchLang: String
    val selectTtsEngine: String
    val selectVoice: String
    val installedVoicesHeader: String
    val networkVoicesHeader: String
    val downloadableVoicesHeader: String
    val listenSample: String
    val voiceSaved: String
    val noVoicesForLanguage: String
    val autoTtsHint: String
    val ttsLangMissingMsg: String
    val openSystemTtsSettings: String
    val installVoiceDataAction: String
    val metadataCorruptedWarning: String
    val exportSuccess: (String) -> String
    val exportFailed: (String) -> String
}

data class TtsVoiceStringsData(
    override val configuredLanguagesHeader: String,
    override val resetLanguageVoice: String,
    override val systemDefaultBadge: String,
    override val defaultFallbackHint: String,
    override val voiceResetToast: String,
    override val selectLanguage: String,
    override val searchLang: String,
    override val selectTtsEngine: String,
    override val selectVoice: String,
    override val installedVoicesHeader: String,
    override val networkVoicesHeader: String,
    override val downloadableVoicesHeader: String,
    override val listenSample: String,
    override val voiceSaved: String,
    override val noVoicesForLanguage: String,
    override val autoTtsHint: String,
    override val ttsLangMissingMsg: String,
    override val openSystemTtsSettings: String,
    override val installVoiceDataAction: String,
    override val metadataCorruptedWarning: String,
    override val exportSuccess: (String) -> String,
    override val exportFailed: (String) -> String
) : TtsVoiceStrings

/**
 * Aggregated localization bundle split into small section data classes so every constructor
 * stays well under Android DEX's 255-register invocation limit.
 */
class AppStrings(
    private val commonGroup: CommonStringsData,
    private val aiGroup: AiStringsData,
    private val ingestionGroup: IngestionStringsData,
    private val readerGroup: ReaderStringsData,
    private val toolsGroup: ToolsStringsData,
    private val ttsGroup: TtsVoiceStringsData,
    val tutorialSections: List<TutorialSection>
) : CommonStrings by commonGroup,
    AiStrings by aiGroup,
    IngestionStrings by ingestionGroup,
    ReaderStrings by readerGroup,
    ToolsStrings by toolsGroup,
    TtsVoiceStrings by ttsGroup {

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AppStrings) return false
        return commonGroup == other.commonGroup &&
            aiGroup == other.aiGroup &&
            ingestionGroup == other.ingestionGroup &&
            readerGroup == other.readerGroup &&
            toolsGroup == other.toolsGroup &&
            ttsGroup == other.ttsGroup &&
            tutorialSections == other.tutorialSections
    }

    override fun hashCode(): Int {
        var result = commonGroup.hashCode()
        result = 31 * result + aiGroup.hashCode()
        result = 31 * result + ingestionGroup.hashCode()
        result = 31 * result + readerGroup.hashCode()
        result = 31 * result + toolsGroup.hashCode()
        result = 31 * result + ttsGroup.hashCode()
        result = 31 * result + tutorialSections.hashCode()
        return result
    }

    override fun toString(): String = "AppStrings(appName=$appName)"
}

private fun buildArabicAppStrings(): AppStrings = AppStrings(
    commonGroup = CommonStringsData(
        appName = "InstaReader Next",
        myAudiobooks = "كتبي الصوتية",
        searchAudiobooks = "البحث في كتبك الصوتية",
        clearSearch = "محو البحث",
        menu = "القائمة الجانبية",
        close = "إغلاق",
        emptyLibrary = "مكتبة كتبك الصوتية فارغة حالياً.\nاضغط على زر إنشاء كتاب صوتي جديد للبدء من ملفات PDF أو EPUB أو Word أو PowerPoint أو Excel أو النصوص أو HTML أو الصور أو روابط الويب.",
        createNewAudiobook = "إنشاء كتاب صوتي جديد",
        uploadFiles = "استيراد ملف (PDF، EPUB، DOCX، TXT، HTML، PPT، Excel، صور، أو ZIP)",
        takePhoto = "التقاط أو إضافة صور",
        readWebUrl = "القراءة من رابط صفحة ويب",
        readText = "قراءة نص مباشر أو منسوخ",
        moreOptions = "مزيد من الخيارات",
        openBookAction = { name -> "فتح الكتاب الصوتي $name" },
        shareAudiobook = "مشاركة الكتاب الصوتي",
        downloadAudiobook = "تنزيل الكتاب الصوتي",
        deleteAudiobook = "حذف الكتاب الصوتي",
        deleteAudiobookConfirm = { name -> "هل تريد حذف الكتاب الصوتي \"$name\" نهائياً؟" },
        renameAudiobook = "إعادة التسمية",
        bookTitleLabel = "اسم الكتاب الصوتي",
        resumePendingPages = "استكمال معالجة الصفحات المتبقية",
        resumePendingConfirm = { name -> "توجد صفحات متبقية في الكتاب الصوتي \"$name\". هل تريد استكمال معالجتها الآن؟" },
        yes = "نعم",
        no = "لا",
        cancel = "إلغاء",
        ok = "موافق",
        save = "حفظ",
        submit = "تأكيد",
        done = "تم",
        back = "رجوع",
        delete = "حذف",
        discard = "تجاهل",
        helpSection = "المساعدة",
        generalSection = "الإعدادات العامة",
        howToUseApp = "كيفية استخدام التطبيق",
        preferences = "التفضيلات",
        ttsAndVoiceSettings = "تنظيم اللغات والأصوات ومحركات النطق",
        changeAppLanguage = "تغيير لغة واجهة التطبيق",
        ocrSettings = "مزودو الذكاء الاصطناعي والـ OCR",
        aboutAndContact = "حول التطبيق والتواصل",
        aboutContent = "InstaReader Next هو قارئ صوتي حر ومفتوح المصدر للكتب والمستندات مصمم خصيصاً للمكفوفين ومستخدمي TalkBack، متوافق مع معايير WCAG 2.0 Level AA.",
        privacyAssurance = "الخصوصية: تُحفظ جميع كتبك وملفاتك وملاحظاتك محلياً على جهازك فقط، وتُشفّر مفاتيح الذكاء الاصطناعي عبر Android Keystore وتُستبعد من النسخ الاحتياطي السحابي.",
        openGithubRepo = "مستودع GitHub",
        shareAppAction = "مشاركة رابط تحميل التطبيق",
        shareAppMessage = "جرّب تطبيق InstaReader Next — قارئ كتب صوتية مفتوح المصدر ومصمم لسهولة الوصول مع TalkBack:\nhttps://github.com/AbdulAziz-Hatem/instareader-next/releases",
        reportBugAction = "الإبلاغ عن خطأ أو اقتراح ميزة",
        configureOcrNow = "فتح إعدادات الذكاء الاصطناعي",
        selectAppLanguage = "اختر لغة التطبيق",
        arabic = "العربية",
        english = "English",
        switchOn = "تشغيل",
        switchOff = "إيقاف",
        selectedState = "محدد",
        selectAction = "تحديد",
        searchHintPlaceholder = "ابحث في القائمة...",
        darkTheme = "الوضع الداكن عالي التباين",
        readWithTalkback = "قراءة نص الصفحة مباشرة عبر TalkBack",
        readWithTalkbackDesc = "يعرض نص الصفحة الحالية كفقرات مستقلة وقابلة للتحديد والاستكشاف لقارئ الشاشة",
        readOnScreenOff = "متابعة القراءة عند إطفاء الشاشة أو تبديل التطبيق",
        readAutomatically = "بدء القراءة تلقائياً فور جاهزية الصفحة الأولى",
        volumeKeySeek = "استخدام أزرار الصوت للتقديم والترجيع داخل القارئ",
        volumeKeySeekDesc = "عند تفعيله في شاشة القراءة: رفع الصوت للتقديم وخفض الصوت للترجيع بدلاً من تغيير مستوى الصوت",
        processingSound = "صوت تنبيه أثناء معالجة الصفحات",
        pageVoiceUpdate = "نطق رقم الصفحة أثناء المعالجة",
        pageTurnSound = "صوت تقليب الصفحة عند الانتقال",
        processCompleteSound = "صوت تنبيه عند اكتمال المعالجة"
    ),
    aiGroup = AiStringsData(
        aiProviderLabel = "مزود الذكاء الاصطناعي النشط للصور والـ PDF المصور",
        aiModelLabel = "النموذج المختار (Model)",
        addAiProvider = "إضافة مزود جديد",
        editAiProvider = "تعديل بيانات المزود",
        deleteAiProviderConfirm = "هل تريد حذف ملف تعريف هذا المزود؟",
        providerTypeLabel = "بروتوكول المزود",
        providerPresetLabel = "اختر قالباً جاهزاً",
        providerNameLabel = "اسم المزود (مثال: Gemini الشخصي)",
        baseUrlLabel = "رابط نقطة النهاية (Base URL)",
        apiKeyLabel = "مفتاح API",
        allowLocalHttpLabel = "السماح باتصال HTTP محلي (LAN / Localhost)",
        allowLocalHttpDesc = "مخصص لخوادم الشبكة المنزلية مثل Ollama أو LM Studio فقط؛ تظل الخوادم البعيدة مقيدة بـ HTTPS.",
        fetchModelsAction = "جلب النماذج من نقطة النهاية",
        fetchingModelsProgress = "جارٍ الاتصال بنقطة النهاية وجلب قائمة النماذج...",
        modelsCountLabel = { count -> "النماذج المتاحة في القائمة ($count)" },
        modelsFetchSuccess = { count -> "تم جلب $count نموذجاً بنجاح" },
        modelsFetchEmpty = "نجح الاتصال لكن نقطة النهاية لم تُرجع قائمة نماذج؛ يمكنك إدخال اسم النموذج يدوياً أدناه.",
        manualModelFallback = "إدخال اسم النموذج يدوياً (خيار احتياطي)",
        noProvidersConfigured = "لم تضف أي مزود ذكاء اصطناعي بعد. أضف Gemini API أو OpenAI أو Anthropic أو أي نقطة نهاية مخصصة لقراءة الصور وملفات PDF المصورة.",
        visionSupportedBadge = "رؤية",
        providerSavedMsg = "تم حفظ إعدادات المزود بنجاح",
        ocrKeyMissingNotice = "هذه الصفحة مصورة وتحتاج إعداد مزود ذكاء اصطناعي ونموذج رؤية فعال في الإعدادات لاستخراج نصها.",
        ocrErrorBannerPrefix = { msg -> "فشل استخراج النص بالذكاء الاصطناعي: $msg" }
    ),
    ingestionGroup = IngestionStringsData(
        choosePages = "اختيار نطاق الصفحات",
        fromPage = "من الصفحة",
        toPage = "إلى الصفحة",
        totalPagesLabel = { total -> "إجمالي صفحات الملف: $total" },
        includePageNumber = "تضمين رقم الصفحة",
        invalidPageRange = "يرجى إدخال أرقام صفحات صحيحة بحيث تكون صفحة البداية أصغر من أو تساوي صفحة النهاية",
        enterPdfPassword = "أدخل كلمة مرور ملف PDF",
        passwordFieldLabel = "كلمة المرور",
        wrongPassword = "كلمة المرور غير صحيحة، حاول مرة أخرى",
        enterWebUrl = "أدخل رابط صفحة الويب",
        invalidUrl = "الرابط غير صالح",
        enterOrPasteText = "أدخل النص أو الصقه هنا",
        paste = "لصق من الحافظة",
        clipboardDetectedHint = "تم اكتشاف محتوى مناسب في الحافظة.",
        emptyInput = "الحقل فارغ، يرجى إدخال نص أولاً",
        addPhotosTitle = "إضافة وتعديل الصور قبل التحويل",
        captureFromCamera = "التقاط صورة بالكاميرا",
        pickFromGallery = "اختيار صور من المعرض",
        processPhotos = "بدء استخراج النص من الصور",
        takePhotoTip = "يرجى التأكد من الإضاءة المناسبة وإبقاء المستند مسطحاً قدر الإمكان للحصول على أعلى دقة.",
        deleteImage = "حذف الصورة",
        cropPhoto = "تعديل وقص الصورة",
        rotateLeft = "تدوير 90 يسار",
        rotateRight = "تدوير 90 يمين",
        resetTransform = "إعادة ضبط",
        cropTrimMargins = "قص الهوامش تلقائياً",
        cropLeft = "الحد الأيسر",
        cropRight = "الحد الأيمن",
        cropTop = "الحد العلوي",
        cropBottom = "الحد السفلي",
        applyChanges = "تطبيق",
        photoCountLabel = { count -> "عدد الصور المضافة: $count" }
    ),
    readerGroup = ReaderStringsData(
        creatingAudiobook = "جارٍ تجهيز الكتاب الصوتي...",
        processingPageProgress = { cur, tot -> "جارٍ معالجة الصفحة $cur من $tot" },
        exportingAudioProgress = { cur, tot -> "جارٍ تصدير الصوت: الصفحة $cur من $tot" },
        pageOfTotal = { cur, tot -> "الصفحة $cur من $tot" },
        play = "تشغيل",
        pause = "إيقاف مؤقت",
        replay = "إعادة تشغيل",
        previous = "السابق",
        next = "التالي",
        rewind10s = "رجوع جملة للخلف",
        forward10s = "تقديم جملة للأمام",
        goToPage = "الانتقال إلى صفحة",
        enterPageNumber = "أدخل رقم الصفحة",
        audiobookCompleted = "هل تريد القراءة من بداية الكتاب الصوتي؟",
        restart = "البدء من البداية",
        avoidTalkbackExportNote = "يرجى تقليل تفعيل TalkBack حتى يكتمل تحويل الصوت.",
        partialExportWarning = "لا تزال هناك صفحات متبقية غير معالجة في هذا الكتاب. هل تريد استكمال معالجتها أولاً أم المتابعة بالصفحات المتاحة حالياً؟",
        completePendingFirst = "استكمال الصفحات المتبقية",
        continueCurrentPages = "المتابعة بالمتاح حالياً",
        audiobookStatsIncomplete = "معالجة الكتاب الصوتي غير مكتملة بعد. استكمل معالجة الصفحات للحصول على إحصائيات كاملة.",
        exitProcessingConfirm = "هل تريد إلغاء العملية الجارية؟",
        tools = "الأدوات",
        settings = "إعدادات القراءة",
        quickBookmarkAction = "إشارة مرجعية سريعة",
        activeUnitBadge = "الموضع الحالي",
        navModeTitle = "وضع التنقل أثناء القراءة",
        pageNavMode = "قراءة صفحة بصفحة",
        paraNavMode = "قراءة فقرة بفقرة",
        wordNavMode = "قراءة كلمة بكلمة",
        wordSpellingNavMode = "قراءة كلمة بكلمة مع التهجي",
        setAudiobookLanguage = "تحديد لغة الكتاب الصوتي",
        detectAutomatically = "الاكتشاف التلقائي للغة النص",
        audioSpeed = "سرعة الصوت",
        audioPitch = "حدة الصوت",
        fontSize = "حجم الخط",
        sleepTimerTitle = "مؤقت النوم",
        sleepTimerOff = "إيقاف",
        sleepTimerMinutes = { mins -> "$mins د" },
        sleepTimerRemaining = { label -> "متبقي $label" },
        sleepTimerExpired = "انتهى مؤقت النوم وتم إيقاف القراءة مؤقتاً.",
        talkbackPageTextLabel = "نص الصفحة الحالية لـ TalkBack",
        talkbackNavDisabledMsg = "وضع القراءة عبر TalkBack مفعّل؛ أوقفه من التفضيلات لاستخدام أوضاع التنقل الصوتية.",
        pageBlankMessage = "هذه الصفحة خالية من النص.",
        ttsUnavailableMsg = "محرك النطق غير متاح أو غير مهيأ لهذه اللغة.",
        recordingFailedShort = "التسجيل قصير جداً أو فشل التقاط الصوت."
    ),
    toolsGroup = ToolsStringsData(
        share = "مشاركة",
        download = "تنزيل إلى مجلد Downloads",
        formatZip = "ملف نسخ احتياطي ZIP (يشمل الملاحظات والإشارات)",
        formatAudio = "ملف صوتي WAV",
        formatText = "ملف نصي TXT",
        shareTextTypeTitle = "اختر طريقة مشاركة النص",
        sharePlainText = "مشاركة كنص عادي مباشر",
        shareTextFile = "مشاركة كملف نصي (TXT)",
        formatDocx = "مستند Word (DOCX)",
        formatEpub = "كتاب إلكتروني EPUB",
        formatPdf = "مستند PDF",
        notes = "الملاحظات",
        textNotes = "ملاحظات نصية",
        voiceNotes = "ملاحظات صوتية",
        textNotesHint = "اكتب ملاحظاتك حول هذا الكتاب...",
        recordVoice = "بدء تسجيل ملاحظة صوتية",
        stopRecording = "إيقاف التسجيل",
        recordingTimerLabel = { dur -> "جارٍ التسجيل: $dur" },
        reviewVoiceRecordingTitle = "مراجعة وحفظ الملاحظة الصوتية",
        previewRecording = "الاستماع للمعاينة",
        stopPreview = "إيقاف المعاينة",
        enterVoiceNoteName = "اسم الملاحظة الصوتية",
        renameVoiceNote = "إعادة تسمية الملاحظة",
        voiceNoteExists = "توجد ملاحظة صوتية بهذا الاسم بالفعل",
        voiceNotesEmpty = "لا توجد ملاحظات صوتية مسجلة بعد.",
        confirmDeleteVoiceNote = "هل تريد حذف هذه الملاحظة الصوتية؟",
        playVoiceNoteAction = { title -> "تشغيل الملاحظة الصوتية: $title" },
        stopVoiceNoteAction = { title -> "إيقاف الملاحظة الصوتية: $title" },
        bookmarks = "الإشارات المرجعية",
        addBookmark = "إضافة إشارة مرجعية للموضع الحالي",
        viewBookmarks = "عرض الإشارات المرجعية",
        bookmarkSaved = "تم حفظ الإشارة المرجعية بنجاح",
        bookmarksEmpty = "لا توجد إشارات مرجعية لهذا الكتاب.",
        confirmDeleteBookmark = "هل تريد حذف هذه الإشارة المرجعية؟",
        searchText = "البحث داخل الكتاب",
        enterSearchText = "أدخل كلمة أو جملة للبحث",
        search = "بحث",
        noSearchMatches = "لم يتم العثور على نتائج مطابقة.",
        trackReading = "تتبع وإحصائيات القراءة",
        bookStatsHeader = "إحصائيات الكتاب الكاملة",
        pageStatsHeader = "إحصائيات الصفحة الحالية",
        totalReadingTime = "إجمالي وقت القراءة المقدر",
        timeRemaining = "الوقت المتبقي المقدر",
        totalWords = "إجمالي الكلمات",
        currentWord = "الكلمة الحالية في الصفحة",
        totalParagraphs = "عدد فقرات الصفحة",
        currentParagraph = "الفقرة الحالية",
        translate = "ترجمة الكتاب الصوتي",
        translateFrom = "الترجمة من",
        translateTo = "الترجمة إلى",
        translatingWait = "جارٍ تنزيل نموذج اللغة والترجمة...",
        translateInternetHint = "يتطلب تنزيل حزم الترجمة اتصالاً بالإنترنت عند الاستخدام الأول فقط، ثم تعمل الترجمة أوفلاين.",
        editCurrentPage = "تعديل نص الصفحة الحالية",
        pageEditorFieldLabel = "نص الصفحة الحالية",
        unsavedChangesMsg = "لديك تعديلات غير محفوظة في هذه الصفحة.",
        copyAudiobookText = "نسخ نص الكتاب",
        textCopied = "تم نسخ النص إلى الحافظة",
        skipText = "تخطي نصوص محددة",
        addSkipText = "إضافة نص لتخطيه أثناء القراءة",
        skipTextHint = "مثال: رقم صفحة متكرر أو ترويسة",
        regexRuleLabel = "استخدام تعبير نمطي (Regex)",
        regexRuleDesc = "لتخطي الأنماط المتغيرة مثل: Page \\d+",
        skipPatternEmptyError = "يرجى إدخال نص أو نمط للتخطي أولاً",
        copyFromCurrentPage = "اختيار سطر من الصفحة الحالية",
        tapLineToInsert = "اضغط على السطر المراد إضافته لقائمة التخطي:",
        skipTextEmpty = "لا توجد قواعد تخطي حالياً.",
        confirmDeleteSkip = "هل تريد حذف قاعدة التخطي هذه؟"
    ),
    ttsGroup = TtsVoiceStringsData(
        configuredLanguagesHeader = "اللغات المُخصّصة والمُستخدمة حالياً",
        resetLanguageVoice = "استعادة الافتراضي",
        systemDefaultBadge = "افتراضي النظام",
        defaultFallbackHint = "تستخدم صوت النظام الافتراضي لهذه اللغة",
        voiceResetToast = "تمت استعادة الصوت الافتراضي للغة",
        selectLanguage = "اللغة المستهدفة",
        searchLang = "البحث في اللغات",
        selectTtsEngine = "محرك النطق (TTS Engine)",
        selectVoice = "الأصوات المتاحة للغة والمحرك",
        installedVoicesHeader = "أصوات مثبتة محلياً (تعمل دون إنترنت)",
        networkVoicesHeader = "أصوات شبكية (تتطلب اتصالاً بالإنترنت)",
        downloadableVoicesHeader = "أصوات غير مثبتة (تحتاج تنزيلاً)",
        listenSample = "تجربة الصوت",
        voiceSaved = "تم حفظ تفضيل الصوت للغة المحددة",
        noVoicesForLanguage = "لم يُبلغ المحرك عن أصوات فردية لهذه اللغة؛ سيستخدم الصوت الافتراضي.",
        autoTtsHint = "يعتمد Auto TTS على القواعد والأصوات التي ضبطتها داخله لكل لغة تلقائياً.",
        ttsLangMissingMsg = "بيانات الصوت للغة المختارة غير مثبتة أو غير مدعومة على هذا المحرك.",
        openSystemTtsSettings = "إعدادات نطق النظام",
        installVoiceDataAction = "تنزيل بيانات الصوت للمحرك",
        metadataCorruptedWarning = "تم استيراد الصفحات، لكن ملف الإشارات المرجعية وتخطي النص تالف في هذا الأرشيف.",
        exportSuccess = { path -> "تم التصدير بنجاح إلى: $path" },
        exportFailed = { err -> "تعذر التصدير: $err" }
    ),
    tutorialSections = listOf(
        TutorialSection(
            title = "1. إنشاء كتاب صوتي واستيراد الصيغ",
            body = "اضغط على زر \"إنشاء كتاب صوتي جديد\" لاستيراد ملفات PDF (النصية أو المحمية بكلمة مرور أو المصورة) وEPUB وDOCX وDOC وPPTX وXLSX وTXT وHTML وصور الكاميرا مع القص والتدوير وروابط الويب وأرشيفات ZIP. يمكنك أيضاً مشاركة الملفات مباشرة إلى التطبيق."
        ),
        TutorialSection(
            title = "2. مزودو الذكاء الاصطناعي والـ OCR",
            body = "من القائمة الجانبية افتح \"مزودو الذكاء الاصطناعي والـ OCR\" لإضافة ملفات تعريف مثل Gemini API أو OpenAI أو Anthropic أو نقاط نهاية مخصصة (بما فيها الخوادم المحلية مثل Ollama)، ثم اضغط \"جلب النماذج\" لاختيار النموذج من القائمة المنسدلة مباشرة."
        ),
        TutorialSection(
            title = "3. تنظيم اللغات والأصوات ومحركات TTS",
            body = "من شاشة تنظيم اللغات والأصوات يمكنك الوصول السريع إلى لغاتك المخصصة، واختيار أي من الـ 63 لغة عبر البحث، والتبديل بين محركات النظام (Google TTS، eSpeak، Auto TTS، Vocalizer وغيرها)، والتمييز بين الأصوات المثبتة محلياً والشبكية وغير المثبتة مع تنزيل بيانات الصوت بنقرة واحدة."
        ),
        TutorialSection(
            title = "4. التحكم في القراءة وميزات TalkBack",
            body = "تنقل صفحة بصفحة أو فقرة بفقرة أو كلمة بكلمة أو بالتهجي، واستخدم مؤقت النوم، وأزرار الصوت اختيارياً، وإشارات القراءة، والملاحظات النصية والصوتية، وتخطي النصوص (بما فيها Regex)، وتصدير الكتاب بـ 6 صيغ مع خيار تضمين أرقام الصفحات ودعم RTL."
        )
    )
)

private fun buildEnglishAppStrings(): AppStrings = AppStrings(
    commonGroup = CommonStringsData(
        appName = "InstaReader Next",
        myAudiobooks = "My Audiobooks",
        searchAudiobooks = "Search your Audiobooks",
        clearSearch = "Clear search",
        menu = "Navigation menu",
        close = "Close",
        emptyLibrary = "Your audiobook library is empty.\nTap Create New Audiobook to convert PDF, EPUB, Word, PowerPoint, Excel, TXT, HTML, Photos, or Web pages into audiobooks.",
        createNewAudiobook = "Create New Audiobook",
        uploadFiles = "Import File (PDF, EPUB, DOCX, TXT, HTML, PPT, Excel, Images, or ZIP)",
        takePhoto = "Capture or Add Photos",
        readWebUrl = "Read from Web Page Link",
        readText = "Read Entered or Copied Text",
        moreOptions = "More options",
        openBookAction = { name -> "Open audiobook $name" },
        shareAudiobook = "Share Audiobook",
        downloadAudiobook = "Download Audiobook",
        deleteAudiobook = "Delete Audiobook",
        deleteAudiobookConfirm = { name -> "Do you want to delete \"$name\"?" },
        renameAudiobook = "Rename",
        bookTitleLabel = "Audiobook Title",
        resumePendingPages = "Process pending pages",
        resumePendingConfirm = { name -> "Some pages in \"$name\" are still pending. Process them now?" },
        yes = "Yes",
        no = "No",
        cancel = "Cancel",
        ok = "OK",
        save = "Save",
        submit = "Submit",
        done = "Done",
        back = "Back",
        delete = "Delete",
        discard = "Discard",
        helpSection = "Help",
        generalSection = "General",
        howToUseApp = "How to use app",
        preferences = "Preferences",
        ttsAndVoiceSettings = "Languages, Voices & TTS Engines",
        changeAppLanguage = "Change App Display Language",
        ocrSettings = "AI Providers & OCR Settings",
        aboutAndContact = "About & Contact",
        aboutContent = "InstaReader Next is a free, open-source document-to-audiobook reader designed for blind and TalkBack users, built to meet WCAG 2.0 Level AA standards.",
        privacyAssurance = "Privacy: All audiobooks, files, and notes remain locally on your device only. AI API keys are encrypted via Android Keystore and excluded from cloud backups.",
        openGithubRepo = "GitHub Repository",
        shareAppAction = "Share App Download Link",
        shareAppMessage = "Try InstaReader Next — a free, open-source audiobook reader designed for TalkBack accessibility:\nhttps://github.com/AbdulAziz-Hatem/instareader-next/releases",
        reportBugAction = "Report Bug or Request Feature",
        configureOcrNow = "Open AI & OCR Settings",
        selectAppLanguage = "Select App Display Language",
        arabic = "العربية",
        english = "English",
        switchOn = "On",
        switchOff = "Off",
        selectedState = "Selected",
        selectAction = "Select",
        searchHintPlaceholder = "Search list...",
        darkTheme = "High-Contrast Dark Theme",
        readWithTalkback = "Access current page text directly with TalkBack",
        readWithTalkbackDesc = "Displays current page text as selectable paragraphs for TalkBack touch exploration",
        readOnScreenOff = "Continue reading when switching apps or screen turns off",
        readAutomatically = "Start reading automatically once Page 1 is ready",
        volumeKeySeek = "Use volume buttons to seek inside Reader",
        volumeKeySeekDesc = "When enabled inside the Reader screen, Volume Up skips forward and Volume Down skips backward",
        processingSound = "Processing indicator sound",
        pageVoiceUpdate = "Announce page numbers during processing",
        pageTurnSound = "Page turn sound",
        processCompleteSound = "Process complete chime"
    ),
    aiGroup = AiStringsData(
        aiProviderLabel = "Active AI Provider for Image & Scanned PDF OCR",
        aiModelLabel = "Selected Model",
        addAiProvider = "Add AI Provider",
        editAiProvider = "Edit Provider",
        deleteAiProviderConfirm = "Delete this AI provider profile?",
        providerTypeLabel = "Provider Protocol",
        providerPresetLabel = "Starter Preset",
        providerNameLabel = "Provider Name (e.g. My Gemini)",
        baseUrlLabel = "Endpoint Base URL",
        apiKeyLabel = "API Key",
        allowLocalHttpLabel = "Allow local HTTP (LAN / Localhost)",
        allowLocalHttpDesc = "For local servers such as Ollama or LM Studio only; remote endpoints still enforce HTTPS.",
        fetchModelsAction = "Fetch Models & Test Endpoint",
        fetchingModelsProgress = "Contacting endpoint and fetching models...",
        modelsCountLabel = { count -> "Available Models ($count)" },
        modelsFetchSuccess = { count -> "Fetched $count models successfully" },
        modelsFetchEmpty = "Connected, but the endpoint returned no model list; you can type a model name manually below.",
        manualModelFallback = "Manual Model Name (Fallback)",
        noProvidersConfigured = "No AI provider configured yet. Add Google Gemini, OpenAI, Anthropic, or a custom endpoint to extract text from photos and scanned PDFs.",
        visionSupportedBadge = "Vision",
        providerSavedMsg = "AI provider saved",
        ocrKeyMissingNotice = "This page is scanned and needs an active AI provider and vision model in Settings to extract text.",
        ocrErrorBannerPrefix = { msg -> "AI OCR failed: $msg" }
    ),
    ingestionGroup = IngestionStringsData(
        choosePages = "Choose Pages",
        fromPage = "From Page",
        toPage = "To Page",
        totalPagesLabel = { total -> "Total pages in file: $total" },
        includePageNumber = "Include page number",
        invalidPageRange = "Please enter valid page numbers where From Page is less than or equal to To Page",
        enterPdfPassword = "Enter PDF Password",
        passwordFieldLabel = "PDF Password",
        wrongPassword = "Incorrect password, please try again",
        enterWebUrl = "Enter webpage link",
        invalidUrl = "Invalid webpage URL",
        enterOrPasteText = "Enter or paste text",
        paste = "Paste from clipboard",
        clipboardDetectedHint = "Clipboard content detected and ready to paste.",
        emptyInput = "Text box is empty",
        addPhotosTitle = "Add & Adjust Photos to Convert",
        captureFromCamera = "Take Photo with Camera",
        pickFromGallery = "Choose Photos from Gallery",
        processPhotos = "Extract Text from Photos",
        takePhotoTip = "Please ensure proper lighting and keep the document as flat as possible for higher accuracy.",
        deleteImage = "Delete Photo",
        cropPhoto = "Crop & Rotate Photo",
        rotateLeft = "Rotate 90 Left",
        rotateRight = "Rotate 90 Right",
        resetTransform = "Reset",
        cropTrimMargins = "Trim Margins Preset",
        cropLeft = "Left edge",
        cropRight = "Right edge",
        cropTop = "Top edge",
        cropBottom = "Bottom edge",
        applyChanges = "Apply",
        photoCountLabel = { count -> "Added photos: $count" }
    ),
    readerGroup = ReaderStringsData(
        creatingAudiobook = "Creating Audiobook...",
        processingPageProgress = { cur, tot -> "Processing page $cur of $tot" },
        exportingAudioProgress = { cur, tot -> "Exporting audio: page $cur of $tot" },
        pageOfTotal = { cur, tot -> "Page $cur of $tot" },
        play = "Play",
        pause = "Pause",
        replay = "Replay",
        previous = "Previous",
        next = "Next",
        rewind10s = "Previous Sentence / Rewind",
        forward10s = "Next Sentence / Forward",
        goToPage = "Go to Page",
        enterPageNumber = "Enter page number",
        audiobookCompleted = "Do you want to read from the beginning of the audiobook?",
        restart = "Restart",
        avoidTalkbackExportNote = "Please avoid heavy TalkBack interruption until audio synthesis completes.",
        partialExportWarning = "Some pages in this audiobook are still pending processing. Process pending pages first or continue with currently available pages?",
        completePendingFirst = "Complete Pending Pages",
        continueCurrentPages = "Continue Current Pages",
        audiobookStatsIncomplete = "Audiobook processing is incomplete. Process remaining pages for complete statistics.",
        exitProcessingConfirm = "Cancel ongoing processing?",
        tools = "Tools",
        settings = "Settings",
        quickBookmarkAction = "Quick Bookmark",
        activeUnitBadge = "Current",
        navModeTitle = "Reading Navigation Mode",
        pageNavMode = "Read page by page",
        paraNavMode = "Read paragraph by paragraph",
        wordNavMode = "Read word by word",
        wordSpellingNavMode = "Read word by word with spelling",
        setAudiobookLanguage = "Set Audiobook Language",
        detectAutomatically = "Detect Automatically",
        audioSpeed = "Audio Speed",
        audioPitch = "Audio Pitch",
        fontSize = "Font Size",
        sleepTimerTitle = "Sleep Timer",
        sleepTimerOff = "Off",
        sleepTimerMinutes = { mins -> "${mins}m" },
        sleepTimerRemaining = { label -> "$label left" },
        sleepTimerExpired = "Sleep timer finished and playback paused.",
        talkbackPageTextLabel = "Current page text for TalkBack",
        talkbackNavDisabledMsg = "TalkBack reading mode is enabled; disable it in Preferences to use speech navigation modes.",
        pageBlankMessage = "Page is blank. No text found.",
        ttsUnavailableMsg = "Text-to-speech engine is unavailable or not ready for this language.",
        recordingFailedShort = "Recording was too short or failed to capture audio."
    ),
    toolsGroup = ToolsStringsData(
        share = "Share",
        download = "Download to Downloads folder",
        formatZip = "Backup ZIP (includes notes, bookmarks & skip text)",
        formatAudio = "Audio (WAV)",
        formatText = "Text (TXT)",
        shareTextTypeTitle = "How do you want to share text?",
        sharePlainText = "Share as Plain Text",
        shareTextFile = "Share as Text File (.txt)",
        formatDocx = "Word Document (DOCX)",
        formatEpub = "ePub Book (EPUB)",
        formatPdf = "PDF Document (PDF)",
        notes = "Notes",
        textNotes = "Text Notes",
        voiceNotes = "Voice Notes",
        textNotesHint = "Write your notes here...",
        recordVoice = "Record Voice Note",
        stopRecording = "Stop Recording",
        recordingTimerLabel = { dur -> "Recording: $dur" },
        reviewVoiceRecordingTitle = "Review & Save Voice Note",
        previewRecording = "Play Preview",
        stopPreview = "Stop Preview",
        enterVoiceNoteName = "Voice note name",
        renameVoiceNote = "Rename Voice Note",
        voiceNoteExists = "A voice note with that name already exists",
        voiceNotesEmpty = "No voice notes recorded yet.",
        confirmDeleteVoiceNote = "Delete this voice note?",
        playVoiceNoteAction = { title -> "Play voice note: $title" },
        stopVoiceNoteAction = { title -> "Stop voice note: $title" },
        bookmarks = "Bookmarks",
        addBookmark = "Bookmark current page and word",
        viewBookmarks = "View Bookmarks",
        bookmarkSaved = "Bookmark saved",
        bookmarksEmpty = "No bookmarks for this audiobook.",
        confirmDeleteBookmark = "Delete this bookmark?",
        searchText = "Search Text",
        enterSearchText = "Enter text to search",
        search = "Search",
        noSearchMatches = "No matching text found.",
        trackReading = "Track Reading & Stats",
        bookStatsHeader = "Audiobook Stats",
        pageStatsHeader = "Current Page Stats",
        totalReadingTime = "Estimated Total Reading Time",
        timeRemaining = "Estimated Time Left",
        totalWords = "Total Words",
        currentWord = "Current Word on Page",
        totalParagraphs = "Total Paragraphs on Page",
        currentParagraph = "Current Paragraph",
        translate = "Translate Audiobook",
        translateFrom = "Translate From",
        translateTo = "Translate To",
        translatingWait = "Downloading language model and translating...",
        translateInternetHint = "Note: First-time translation for a language pair requires internet once to download its pack; afterward it works offline.",
        editCurrentPage = "Edit Current Page Text",
        pageEditorFieldLabel = "Page Text",
        unsavedChangesMsg = "You have unsaved edits on this page.",
        copyAudiobookText = "Copy Audiobook Text",
        textCopied = "Text copied to clipboard",
        skipText = "Skip Text",
        addSkipText = "Add text to skip while reading",
        skipTextHint = "e.g., repeated header or page footer",
        regexRuleLabel = "Regular Expression (Regex)",
        regexRuleDesc = "Match varying patterns such as Page \\d+",
        skipPatternEmptyError = "Please enter text or a pattern to skip first",
        copyFromCurrentPage = "Pick line from current page",
        tapLineToInsert = "Tap any line below to add it as a skip rule:",
        skipTextEmpty = "No skip text rules yet.",
        confirmDeleteSkip = "Delete this skip rule?"
    ),
    ttsGroup = TtsVoiceStringsData(
        configuredLanguagesHeader = "Configured & Library Languages",
        resetLanguageVoice = "Reset Default",
        systemDefaultBadge = "System Default",
        defaultFallbackHint = "Uses system default voice for this language",
        voiceResetToast = "Reset language voice to system default",
        selectLanguage = "Language",
        searchLang = "Search language",
        selectTtsEngine = "TTS Engine",
        selectVoice = "Available Voices",
        installedVoicesHeader = "Installed Offline Voices",
        networkVoicesHeader = "Network Voices",
        downloadableVoicesHeader = "Not Installed (Downloadable)",
        listenSample = "Test Sample",
        voiceSaved = "Voice preference saved",
        noVoicesForLanguage = "No individual voices reported for this language; the engine default will be used.",
        autoTtsHint = "Auto TTS automatically uses the per-language voices configured inside the Auto TTS app.",
        ttsLangMissingMsg = "Voice data for the selected language is not installed or unsupported on this TTS engine.",
        openSystemTtsSettings = "System TTS Settings",
        installVoiceDataAction = "Install Engine Voice Data",
        metadataCorruptedWarning = "Pages restored, though bookmarks and skip rules metadata was corrupted in this archive.",
        exportSuccess = { path -> "Exported successfully to: $path" },
        exportFailed = { err -> "Export failed: $err" }
    ),
    tutorialSections = listOf(
        TutorialSection(
            title = "1. Creating an Audiobook & Supported Formats",
            body = "Tap \"Create New Audiobook\" to import PDF (text, password-protected, or scanned), EPUB, DOCX, DOC, PPTX, XLSX, TXT, HTML, camera/gallery photos (with Crop & Rotate), webpage links, or backup ZIP files. You can also share files directly into InstaReader Next."
        ),
        TutorialSection(
            title = "2. Dynamic AI Providers & OCR",
            body = "Open \"AI Providers & OCR Settings\" from the drawer to add Gemini API, OpenAI, Anthropic, or custom/local endpoints (such as Ollama), then tap \"Fetch Models\" to select any model from an accessible dropdown."
        ),
        TutorialSection(
            title = "3. Organized Languages, Voices & TTS Engines",
            body = "Quickly review your configured languages, pick from 63 searchable languages, switch engines cleanly even if the default engine fails, and browse installed offline vs network vs downloadable voices with native samples."
        ),
        TutorialSection(
            title = "4. Reading Controls & TalkBack Accessibility",
            body = "Navigate by Page, Paragraph, Word, or Word with Spelling, set a Sleep Timer, use optional Volume-Key seeking, bookmarks, text/voice notes (with review & rename), Regex skip rules, reading stats, and 6-format export with optional page numbers and RTL support."
        )
    )
)

val ArabicAppStrings: AppStrings = buildArabicAppStrings()

val EnglishAppStrings: AppStrings = buildEnglishAppStrings()

val LocalAppStrings = staticCompositionLocalOf { ArabicAppStrings }
