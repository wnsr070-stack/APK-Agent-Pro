package com.example.data.local

/**
 * Built-in skills modeled directly after the reference screenshots (18 core skills),
 * each linked to a real capability inside APK Agent Pro.
 */
object BuiltInSkills {
    val defaultSkills: List<SkillEntity> = listOf(
        SkillEntity(
            id = "skill_ui_resources",
            name = "إضافة موارد وعناصر واجهة جديدة",
            whenToUse = "عند تعديل ملفات XML أو JSON أو إضافة نصوص وألوان لمشروع مستورد.",
            instructions = "افتح ملف الموارد المستهدف، أنشئ نسخة احتياطية أولاً، وتحقق من سلامة بنية XML قبل الحفظ.",
            linkedAction = "code_inspector_edit",
            assignedAgentId = "coder",
            permissionsNote = "Workspace Read/Write (Backup enforced)",
            compatibility = "Android 8.0+ / XML & JSON",
            version = "1.2.0"
        ),
        SkillEntity(
            id = "skill_anim_template",
            name = "قالب: أنيميشن",
            whenToUse = "عند فحص أو إضافة تعريفات حركة داخل مجلد res/anim.",
            instructions = "تحقق من مدة الحركة وخصائص alpha/translate وأعد توليد Diff واضح قبل التطبيق.",
            linkedAction = "patch_preview",
            assignedAgentId = "coder",
            permissionsNote = "Read-only template preview",
            compatibility = "Android View / Compose",
            version = "1.0.1"
        ),
        SkillEntity(
            id = "skill_button_dialog_template",
            name = "قالب: زر ورسالة وتأكيد",
            whenToUse = "عند اقتراح تدفق تأكيد آمن قبل العمليات الحساسة.",
            instructions = "تأكد من وجود زر تأكيد واضح ورسالة تشرح أثر التعديل مع إمكانية التراجع.",
            linkedAction = "workspace_approval",
            assignedAgentId = "coordinator",
            permissionsNote = "No elevated permissions",
            compatibility = "Universal",
            version = "1.0.0"
        ),
        SkillEntity(
            id = "skill_explain_simply",
            name = "الشرح للمستخدم ببساطة",
            whenToUse = "في جميع التقارير والردود الموجهة للمستخدم.",
            instructions = "استخدم لغة عربية أو إنجليزية واضحة مع فصل النتائج الفعلية عمّا تم تخطيه.",
            linkedAction = "execution_report",
            assignedAgentId = "coordinator",
            permissionsNote = "Local report generation",
            compatibility = "AR / EN",
            version = "1.1.0"
        ),
        SkillEntity(
            id = "skill_verify_error_fix",
            name = "إصلاح VerifyError والانهيار بعد التعديل",
            whenToUse = "عند مراجعة ملفات DEX أو تقارير أخطاء البناء والتوافق.",
            instructions = "افحص ترويسات DEX وأحجام جداول المعرّفات وتأكد من عدم وجود تعارضات في النسخ الاحتياطية.",
            linkedAction = "dex_inspector",
            assignedAgentId = "repair",
            permissionsNote = "DEX Header Inspection",
            compatibility = "DEX 035-040",
            version = "1.3.0"
        ),
        SkillEntity(
            id = "skill_java_class_check",
            name = "كتابة كلاس Java حقيقي وتجميعه على الهاتف",
            whenToUse = "عند فحص ملفات Java/Kotlin داخل مشروع مستورد.",
            instructions = "تحقق من هيكل الحزمة وصحة الصياغة ووضّح أن التجميع الكامل يتطلب Gradle/JDK خارجياً.",
            linkedAction = "build_validator",
            assignedAgentId = "repair",
            permissionsNote = "Project source validation",
            compatibility = "Java 11+ / Kotlin",
            version = "1.0.2"
        ),
        SkillEntity(
            id = "skill_native_elf",
            name = "استكشاف الأكواد الأصلية (Native) والمكتبات الخارجية",
            whenToUse = "عند وجود ملفات .so داخل مجلد lib/.",
            instructions = "اقرأ ترويسة ELF لتحديد المعمارية (ARM64/ARMv7/x86_64) وحجم المكتبة وتصنيفها.",
            linkedAction = "elf_inspector",
            assignedAgentId = "analyzer",
            permissionsNote = "Read-only ELF header parse",
            compatibility = "ELF32 / ELF64",
            version = "1.4.0"
        ),
        SkillEntity(
            id = "skill_notifications_overlay",
            name = "الإشعارات والنافذة العائمة",
            whenToUse = "عند تحليل أذونات الإشعارات والواجهات العائمة في Manifest.",
            instructions = "افحص الأذونات الحساسة مثل POST_NOTIFICATIONS و SYSTEM_ALERT_WINDOW وقدّم تحذيراً واضحاً.",
            linkedAction = "permissions_analyzer",
            assignedAgentId = "analyzer",
            permissionsNote = "Manifest permission audit",
            compatibility = "Android 8.0-16",
            version = "1.0.0"
        ),
        SkillEntity(
            id = "skill_r8_proguard",
            name = "قراءة الكود المشوّش (R8 / ProGuard)",
            whenToUse = "عند رصد أسماء أصناف قصيرة أو ملفات mapping في المشروع.",
            instructions = "قدّم مؤشرات التشويش (a/b/c) دون تخمين سلوك غير مؤكد، مع إظهار إحصائيات DEX الفعلية.",
            linkedAction = "dex_inspector",
            assignedAgentId = "analyzer",
            permissionsNote = "Read-only static metrics",
            compatibility = "R8 / ProGuard",
            version = "1.1.0"
        ),
        SkillEntity(
            id = "skill_parallel_edits",
            name = "تنفيذ عدة تعديلات مستقلة في نفس الوقت",
            whenToUse = "عند تطبيق مجموعة Patch متوافقة على ملفات مختلفة.",
            instructions = "تحقق من عدم تضارب المسارات، خذ Backup لكل ملف قبل التعديل، ثم سجّل النتائج.",
            linkedAction = "patch_manager",
            assignedAgentId = "coordinator",
            permissionsNote = "Scoped workspace write",
            compatibility = "Multi-file projects",
            version = "1.0.0"
        ),
        SkillEntity(
            id = "skill_flutter_rn",
            name = "Flutter و React Native",
            whenToUse = "عند تحليل APK للتحقق من وجود libflutter.so أو index.android.bundle.",
            instructions = "اكشف أُطر العمل الهجينة من خلال المكتبات الأصلية والأصول واعرضها في تقرير التحليل.",
            linkedAction = "apk_analysis",
            assignedAgentId = "analyzer",
            permissionsNote = "Read-only archive scan",
            compatibility = "Flutter / RN / Unity",
            version = "1.2.0"
        ),
        SkillEntity(
            id = "skill_app_recon",
            name = "استطلاع التطبيق وفهم بنيته",
            whenToUse = "الخطوة الأولى عند اختيار تطبيق مثبت أو استيراد APK.",
            instructions = "اجمع الحزمة، الإصدار، SDK، SHA-256، DEX، المكتبات الأصلية، والأذونات في تقرير منظم.",
            linkedAction = "apk_analysis",
            assignedAgentId = "analyzer",
            permissionsNote = "PackageManager / SAF",
            compatibility = "APK / ZIP",
            version = "1.5.0"
        ),
        SkillEntity(
            id = "skill_text_colors_icons",
            name = "تغيير النصوص والألوان والأيقونات",
            whenToUse = "عند تحرير strings.xml و colors.xml في مشروع مصرح به.",
            instructions = "أنشئ Diff قبل وبعد التغيير وتأكد من الحفاظ على رموز الموارد وسلامة التشفير UTF-8.",
            linkedAction = "code_inspector_edit",
            assignedAgentId = "coder",
            permissionsNote = "Workspace Read/Write",
            compatibility = "XML Resources",
            version = "1.1.0"
        ),
        SkillEntity(
            id = "skill_safe_modification",
            name = "طريقة تعديل آمنة",
            whenToUse = "قبل أي عملية كتابة أو حذف أو تطبيق Patch.",
            instructions = "النسخ الاحتياطي إلزامي، احسب SHA-256 قبل وبعد، وامنع المسارات الخطرة (Zip-Slip).",
            linkedAction = "backup_manager",
            assignedAgentId = "repair",
            permissionsNote = "Safety Policy Enforcer",
            compatibility = "Universal",
            version = "2.0.0"
        ),
        SkillEntity(
            id = "skill_smali_basics",
            name = "أساسيات smali الصحيحة",
            whenToUse = "عند فتح ملفات .smali في Code Inspector.",
            instructions = "فعّل تلوين الصياغة لوسوم .class و .method و invoke-* وأظهر التحقق البنيوي الأساسي.",
            linkedAction = "code_inspector",
            assignedAgentId = "coder",
            permissionsNote = "Syntax highlight & audit",
            compatibility = "Smali",
            version = "1.0.3"
        ),
        SkillEntity(
            id = "skill_storage_prefs",
            name = "فهم حفظ البيانات والإعدادات",
            whenToUse = "عند مراجعة ملفات الإعدادات وXML والتخزين الآمن.",
            instructions = "ابحث عن SharedPreferences أو DataStore وتحقق من عدم وجود مفاتيح سرية مكشوفة.",
            linkedAction = "code_search",
            assignedAgentId = "analyzer",
            permissionsNote = "Static text scan",
            compatibility = "Android Storage",
            version = "1.1.0"
        ),
        SkillEntity(
            id = "skill_trace_ui_code",
            name = "تتبع زر أو نص في الواجهة إلى الكود",
            whenToUse = "عند البحث عن نص محدد داخل ملفات المشروع المستورد.",
            instructions = "ابحث عبر الملفات النصية واعرض المسار ورقم السطر والسياق المحيط.",
            linkedAction = "code_search",
            assignedAgentId = "analyzer",
            permissionsNote = "Workspace read-only",
            compatibility = "Text / XML / KT / Java",
            version = "1.2.0"
        ),
        SkillEntity(
            id = "skill_webview_hybrid",
            name = "تطبيقات الويب (Cordova / Capacitor / WebView)",
            whenToUse = "عند وجود ملفات HTML/JS/CSS داخل assets/.",
            instructions = "ارصد أطر العمل المعتمدة على WebView واستعرض أصول الويب بأمان دون تنفيذها.",
            linkedAction = "apk_analysis",
            assignedAgentId = "analyzer",
            permissionsNote = "Read-only assets inspection",
            compatibility = "Cordova / Capacitor",
            version = "1.0.0"
        )
    )
}
