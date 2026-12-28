#!/usr/bin/env python3
"""Yaman FM 1.65 patch: Anis-style Mango sign-in screen + ML Kit auto-read of the code image."""
import pathlib, sys
root = pathlib.Path(sys.argv[1])
mj = root / 'app/src/main/java/pp/ua/yaman/fm/Mango.java'
s = mj.read_text(encoding='utf-8')

start = s.index('    void manualForm() {')
end = s.index('    static final String CAP =')
NEW = r'''    boolean loginPhone = false;          // the sign-in form's chosen tab: false = email, true = phone
    com.google.mlkit.vision.text.TextRecognizer capOcr;   // on-device reader for the code image

    GradientDrawable tabBg(boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(on ? MainActivity.ORANGE : MainActivity.CARD);
        g.setCornerRadius(dp(14));
        g.setStroke(dp(1), on ? MainActivity.ORANGE : MainActivity.LINE);
        return g;
    }

    TextView segTab(String label, boolean on) {
        TextView t = txt(label, 13, on ? 0xFFFFFFFF : MainActivity.TXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), dp(12), dp(10), dp(12));
        t.setBackground(tabBg(on));
        return t;
    }

    /** Reads the code image with Google ML Kit on the device and fills the code field, as the Anis app does. */
    void autoReadCaptcha(final Bitmap bm) {
        if (bm == null) return;
        try {
            if (capOcr == null) capOcr = com.google.mlkit.vision.text.TextRecognition.getClient(
                com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS);
            final com.google.mlkit.vision.common.InputImage in = com.google.mlkit.vision.common.InputImage.fromBitmap(bm, 0);
            capOcr.process(in).addOnSuccessListener(v -> {
                String t = v.getText() == null ? "" : v.getText();
                String clean = t.replaceAll("[^A-Za-z0-9]", "").toUpperCase(java.util.Locale.US);
                if (clean.isEmpty()) {
                    st(a.T("تعذر التعرف التلقائي على رمز التحقق، يرجى كتابته يدوياً", "Couldn't read the code automatically, please type it"));
                } else if (etCode != null && etCode.getText().toString().trim().isEmpty()) {
                    etCode.setText(clean);
                    stOk(a.T("تمت قراءة الرمز تلقائياً", "Code read automatically"));
                }
            }).addOnFailureListener(e ->
                st(a.T("تعذر التعرف التلقائي على رمز التحقق، يرجى كتابته يدوياً", "Couldn't read the code automatically, please type it")));
        } catch (Throwable t) {
            diag("captcha OCR unavailable: " + t.getClass().getSimpleName());
        }
    }

    /** The sign-in screen, in the Anis app's Mango layout: email/phone tabs, code image read automatically. */
    void manualForm() {
        body.removeAllViews();
        if (admin) { step = 1; inUpload = false; stepBar(); }

        TextView title = txt(a.T("مانجو", "Mango"), 22, MainActivity.TXT, true);
        title.setGravity(Gravity.CENTER);
        body.addView(title, lpm(-1, -2, 0, 6, 0, 2));
        TextView sub = txt(a.T("سجل دخولك واختر جهازك", "Sign in and pick your device"), 12, MainActivity.DIM, false);
        sub.setGravity(Gravity.CENTER);
        body.addView(sub, lpm(-1, -2, 0, 0, 0, 10));

        final TextView tEmail = segTab(a.T("البريد الإلكتروني", "Email"), !loginPhone);
        final TextView tPhone = segTab(a.T("رقم الهاتف", "Phone number"), loginPhone);
        LinearLayout tabRow = new LinearLayout(a); tabRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp0 = new LinearLayout.LayoutParams(0, -2, 1f); lp0.setMargins(0, 0, dp(4), 0);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, -2, 1f); lp1.setMargins(dp(4), 0, 0, 0);
        tabRow.addView(tEmail, lp0); tabRow.addView(tPhone, lp1);
        body.addView(tabRow, lpm(-1, -2, 0, 0, 0, 6));

        TextView hint = txt(a.T("اختر البريد الإلكتروني أو رقم الهاتف لحساب مانجو ثم أدخل بيانات حسابك",
                                "Pick your Mango account's email or phone number, then enter its details"), 12, MainActivity.DIM, false);
        hint.setGravity(Gravity.CENTER);
        body.addView(hint, lpm(-1, -2, 0, 2, 0, 6));

        etUser = field(loginPhone ? a.T("رقم الهاتف", "Phone number") : a.T("البريد الإلكتروني", "Email"), user,
                       loginPhone ? InputType.TYPE_CLASS_PHONE : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS));
        etArea = field(a.T("كود الدولة", "Country code"), area, InputType.TYPE_CLASS_PHONE);
        etArea.setVisibility(loginPhone ? View.VISIBLE : View.GONE);
        etPass = passField();
        etCode = field(a.T("رمز التحقق", "Verification code"), "",
                       InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);

        android.widget.FrameLayout capCard = new android.widget.FrameLayout(a);
        GradientDrawable cbg = new GradientDrawable(); cbg.setColor(0xFFFFFFFF); cbg.setCornerRadius(dp(13)); cbg.setStroke(dp(1), MainActivity.LINE);
        capCard.setBackground(cbg);
        captcha = new ImageView(a); captcha.setScaleType(ImageView.ScaleType.FIT_CENTER);
        capCard.addView(captcha, new android.widget.FrameLayout.LayoutParams(-1, dp(96)));
        body.addView(capCard, lpm(-1, -2, 0, 8, 0, 2));

        capTimer = txt("", 12, MainActivity.DIM, false);
        capTimer.setGravity(Gravity.CENTER);
        body.addView(capTimer, lpm(-1, -2, 0, 0, 0, 2));
        TextView ref = button(a.T("صورة جديدة", "New image"));
        ref.setOnClickListener(v -> { if (capBusy) return; loadCaptcha(); });
        body.addView(ref, lpm(-1, -2, 0, 0, 0, 4));

        TextView go = txt(a.T("تسجيل الدخول", "Sign in"), 15, 0xFFFFFFFF, true);
        go.setGravity(Gravity.CENTER);
        go.setPadding(dp(13), dp(14), dp(13), dp(14));
        GradientDrawable gg = new GradientDrawable(); gg.setColor(MainActivity.ORANGE); gg.setCornerRadius(dp(14));
        go.setBackground(gg);
        go.setOnClickListener(v -> doLogin());
        body.addView(go, lpm(-1, -2, 0, 10, 0, 0));

        final Runnable apply = new Runnable() { public void run() {
            tEmail.setBackground(tabBg(!loginPhone)); tEmail.setTextColor(!loginPhone ? 0xFFFFFFFF : MainActivity.TXT);
            tPhone.setBackground(tabBg(loginPhone)); tPhone.setTextColor(loginPhone ? 0xFFFFFFFF : MainActivity.TXT);
            etUser.setSingleLine(true);
            etUser.setInputType(loginPhone ? InputType.TYPE_CLASS_PHONE : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS));
            etUser.setHint(loginPhone ? a.T("رقم الهاتف", "Phone number") : a.T("البريد الإلكتروني", "Email"));
            etArea.setVisibility(loginPhone ? View.VISIBLE : View.GONE);
        } };
        tEmail.setOnClickListener(v -> { loginPhone = false; apply.run(); });
        tPhone.setOnClickListener(v -> { loginPhone = true; apply.run(); });

        st(a.T("سجّل الدخول لحساب مانجو", "Sign in to your Mango account"));
        if (codeKey.isEmpty()) loadCaptcha();
    }

'''
s = s[:start] + NEW + s[end:]

old = '                    if (captcha != null) captcha.setImageBitmap(bm);'
if 'autoReadCaptcha(bm);' not in s:
    if old not in s:
        raise SystemExit('captcha.setImageBitmap line not found')
    s = s.replace(old, old + '\n                    autoReadCaptcha(bm);', 1)

mj.write_text(s, encoding='utf-8')

bg = root / 'app/build.gradle'
b = bg.read_text(encoding='utf-8')
b = b.replace('versionCode 164', 'versionCode 165').replace("versionName '1.64'", "versionName '1.65'")
dep = "implementation 'androidx.mediarouter:mediarouter:1.6.0'; }"
if 'com.google.mlkit:text-recognition' not in b:
    if dep not in b:
        raise SystemExit('dependencies line not found')
    b = b.replace(dep, "implementation 'androidx.mediarouter:mediarouter:1.6.0';\n    implementation 'com.google.android.gms:play-services-mlkit-text-recognition:19.0.1'; }", 1)
bg.write_text(b, encoding='utf-8')
print('Yaman FM 1.65 patch applied')
