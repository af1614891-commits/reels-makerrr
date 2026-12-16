# Reels Cutter Studio (Flat ZIP Structure)

هذا الملف المضغوط يحتوي على **ملفات مسطحة مباشرة في الجذر** بدون أي مجلدات فرعية متداخلة، لسهولة الرفع من الهاتف أو الحاسوب إلى GitHub.

## كيفية الرفع على GitHub
1. استخرج ملف الـ ZIP أو ارفع محتوياته مباشرة إلى مستودع GitHub جديد.
2. أنشئ ملف Workflow في مسار:
   `.github/workflows/build-apk.yml`
   وانسخ إليه محتوى `build-apk.yml` الموجود داخل هذا الأرشيف.
3. سيقوم GitHub Actions تلقائياً بترتيب الملفات داخل شجرة Android القياسية وبناء `app-debug.apk` ورفعه كـ Artifact.
