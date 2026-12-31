package pp.ua.yaman.fm;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 1.5.05: MetaMango tab, simplified and fully Arabic.
 *  One flow: sign in → pick your device → add your M3U audios (the Yaman FM list with your token).
 *  Uses the same MetaMango account API as before; the mode (night/day) follows the app. */
final class MangoTab {

    private final Activity a;
    private final YamanSession session;
    private final boolean dark;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean closed;

    void close() {
        closed = true;
        workStop = true;
        main.removeCallbacksAndMessages(null);
        io.shutdownNow();
    }

    private void postUi(Runnable action) {
        if (closed) return;
        main.post(() -> { if (!closed && !a.isDestroyed()) action.run(); });
    }

    private LinearLayout content;
    private ScrollView scroll;

    private String token = "";
    private String loginErrorText = "";
    private EditText emailField, passField, codeField;
    private boolean loginPhone;
    private String phoneCode = "";
    private String phoneIso = "";
    private boolean manualCountry;
    private TextView phoneCodeBtn;
    private static final String[][] COUNTRIES = {
            {"967", "🇾🇪", "اليمن", "Yemen"},
            {"966", "🇸🇦", "المملكة العربية السعودية", "Saudi Arabia"},
            {"971", "🇦🇪", "الإمارات العربية المتحدة", "United Arab Emirates"},
            {"968", "🇴🇲", "عمان", "Oman"},
            {"974", "🇶🇦", "قطر", "Qatar"},
            {"965", "🇰🇼", "الكويت", "Kuwait"},
            {"973", "🇧🇭", "البحرين", "Bahrain"},
            {"20", "🇪🇬", "مصر", "Egypt"},
            {"962", "🇯🇴", "الأردن", "Jordan"},
            {"964", "🇮🇶", "العراق", "Iraq"},
            {"963", "🇸🇾", "سوريا", "Syria"},
            {"961", "🇱🇧", "لبنان", "Lebanon"},
            {"970", "🇵🇸", "فلسطين", "Palestine"},
            {"249", "🇸🇩", "السودان", "Sudan"},
            {"212", "🇲🇦", "المغرب", "Morocco"},
            {"213", "🇩🇿", "الجزائر", "Algeria"},
            {"216", "🇹🇳", "تونس", "Tunisia"},
            {"218", "🇱🇾", "ليبيا", "Libya"},
            {"90", "🇹🇷", "ديك رومى", "Turkey"},
            {"1", "🇺🇸", "الولايات المتحدة", "United States"},
            {"44", "🇬🇧", "المملكة المتحدة", "United Kingdom"},
            {"33", "🇫🇷", "فرنسا", "France"},
            {"49", "🇩🇪", "ألمانيا", "Germany"},
            {"91", "🇮🇳", "الهند", "India"},
            {"93", "🇦🇫", "أفغانستان", "Afghanistan"},
            {"358", "🇦🇽", "جزر آلاند", "Aland Islands"},
            {"355", "🇦🇱", "ألبانيا", "Albania"},
            {"1", "🇦🇸", "ساموا الأمريكية", "American Samoa"},
            {"376", "🇦🇩", "أندورا", "Andorra"},
            {"244", "🇦🇴", "أنغولا", "Angola"},
            {"1", "🇦🇮", "أنغيلا", "Anguilla"},
            {"672", "🇦🇶", "أنتاركتيكا", "Antarctica"},
            {"1", "🇦🇬", "أنتيغوا وبربودا", "Antigua and Barbuda"},
            {"54", "🇦🇷", "الأرجنتين", "Argentina"},
            {"374", "🇦🇲", "أرمينيا", "Armenia"},
            {"297", "🇦🇼", "أروبا", "Aruba"},
            {"61", "🇦🇺", "أستراليا", "Australia"},
            {"43", "🇦🇹", "النمسا", "Austria"},
            {"994", "🇦🇿", "أذربيجان", "Azerbaijan"},
            {"880", "🇧🇩", "بنغلاديش", "Bangladesh"},
            {"1", "🇧🇧", "بربادوس", "Barbados"},
            {"375", "🇧🇾", "بيلاروسيا", "Belarus"},
            {"32", "🇧🇪", "بلجيكا", "Belgium"},
            {"501", "🇧🇿", "بليز", "Belize"},
            {"229", "🇧🇯", "بنين", "Benin"},
            {"1", "🇧🇲", "برمودا", "Bermuda"},
            {"975", "🇧🇹", "بوتان", "Bhutan"},
            {"591", "🇧🇴", "بوليفيا", "Bolivia"},
            {"599", "🇧🇶", "بونير، سينت أوستاتيوس وسابا", "Bonaire, Sint Eustatius and Saba"},
            {"387", "🇧🇦", "البوسنة والهرسك", "Bosnia and Herzegovina"},
            {"267", "🇧🇼", "بوتسوانا", "Botswana"},
            {"0055", "🇧🇻", "جزيرة بوفيت", "Bouvet Island"},
            {"55", "🇧🇷", "البرازيل", "Brazil"},
            {"246", "🇮🇴", "أراضي المحيط الهندي البريطاني", "British Indian Ocean Territory"},
            {"673", "🇧🇳", "بروناي", "Brunei"},
            {"359", "🇧🇬", "بلغاريا", "Bulgaria"},
            {"226", "🇧🇫", "بوركينا فاسو", "Burkina Faso"},
            {"257", "🇧🇮", "بوروندي", "Burundi"},
            {"855", "🇰🇭", "كمبوديا", "Cambodia"},
            {"237", "🇨🇲", "الكاميرون", "Cameroon"},
            {"1", "🇨🇦", "كندا", "Canada"},
            {"238", "🇨🇻", "الرأس الأخضر", "Cape Verde"},
            {"1", "🇰🇾", "جزر كايمان", "Cayman Islands"},
            {"236", "🇨🇫", "جمهورية أفريقيا الوسطى", "Central African Republic"},
            {"235", "🇹🇩", "تشاد", "Chad"},
            {"56", "🇨🇱", "تشيلي", "Chile"},
            {"86", "🇨🇳", "الصين", "China"},
            {"61", "🇨🇽", "جزيرة عيد الميلاد", "Christmas Island"},
            {"61", "🇨🇨", "جزر كوكوس (كيلينغ)", "Cocos (Keeling) Islands"},
            {"57", "🇨🇴", "كولومبيا", "Colombia"},
            {"269", "🇰🇲", "جزر القمر", "Comoros"},
            {"242", "🇨🇬", "الكونغو", "Congo"},
            {"682", "🇨🇰", "كوك جزر", "Cook Islands"},
            {"506", "🇨🇷", "كوستاريكا", "Costa Rica"},
            {"385", "🇭🇷", "كرواتيا", "Croatia"},
            {"53", "🇨🇺", "كوبا", "Cuba"},
            {"599", "🇨🇼", "كوراساو", "Curaçao"},
            {"357", "🇨🇾", "قبرص", "Cyprus"},
            {"420", "🇨🇿", "الجمهورية التشيكية", "Czech Republic"},
            {"243", "🇨🇩", "جمهورية الكونغو الديمقراطية", "Democratic Republic of the Congo"},
            {"45", "🇩🇰", "الدنمارك", "Denmark"},
            {"253", "🇩🇯", "جيبوتي", "Djibouti"},
            {"1", "🇩🇲", "دومينيكا", "Dominica"},
            {"1", "🇩🇴", "جمهورية الدومينيكان", "Dominican Republic"},
            {"593", "🇪🇨", "الاكوادور", "Ecuador"},
            {"503", "🇸🇻", "السلفادور", "El Salvador"},
            {"240", "🇬🇶", "غينيا الاستوائية", "Equatorial Guinea"},
            {"291", "🇪🇷", "إريتريا", "Eritrea"},
            {"372", "🇪🇪", "إستونيا", "Estonia"},
            {"268", "🇸🇿", "الإسواتين", "Eswatini"},
            {"251", "🇪🇹", "أثيوبيا", "Ethiopia"},
            {"500", "🇫🇰", "جزر فوكلاند", "Falkland Islands"},
            {"298", "🇫🇴", "جزر فارو", "Faroe Islands"},
            {"679", "🇫🇯", "جزر فيجي", "Fiji Islands"},
            {"358", "🇫🇮", "فنلندا", "Finland"},
            {"594", "🇬🇫", "غويانا الفرنسية", "French Guiana"},
            {"689", "🇵🇫", "بولينيزيا الفرنسية", "French Polynesia"},
            {"262", "🇹🇫", "الأقاليم الجنوبية الفرنسية", "French Southern Territories"},
            {"241", "🇬🇦", "الجابون", "Gabon"},
            {"995", "🇬🇪", "جورجيا", "Georgia"},
            {"233", "🇬🇭", "غانا", "Ghana"},
            {"350", "🇬🇮", "جبل طارق", "Gibraltar"},
            {"30", "🇬🇷", "اليونان", "Greece"},
            {"299", "🇬🇱", "غرينلاند", "Greenland"},
            {"1", "🇬🇩", "غرينادا", "Grenada"},
            {"590", "🇬🇵", "غواديلوب", "Guadeloupe"},
            {"1", "🇬🇺", "غوام", "Guam"},
            {"502", "🇬🇹", "غواتيمالا", "Guatemala"},
            {"44", "🇬🇬", "غيرنسي", "Guernsey"},
            {"224", "🇬🇳", "غينيا", "Guinea"},
            {"245", "🇬🇼", "غينيا بيساو", "Guinea-Bissau"},
            {"592", "🇬🇾", "غيانا", "Guyana"},
            {"509", "🇭🇹", "هايتي", "Haiti"},
            {"672", "🇭🇲", "سمعت جزيرة وجزر ماكدونالد", "Heard Island and McDonald Islands"},
            {"504", "🇭🇳", "هندوراس", "Honduras"},
            {"852", "🇭🇰", "هونغ كونغ س.", "Hong Kong S.A.R."},
            {"36", "🇭🇺", "هنغاريا", "Hungary"},
            {"354", "🇮🇸", "أيسلندا", "Iceland"},
            {"62", "🇮🇩", "أندونيسيا", "Indonesia"},
            {"98", "🇮🇷", "إيران", "Iran"},
            {"353", "🇮🇪", "أيرلندا", "Ireland"},
            {"972", "🇮🇱", "إسرائيل", "Israel"},
            {"39", "🇮🇹", "إيطاليا", "Italy"},
            {"225", "🇨🇮", "كوت ديفوار (ساحل العاج)", "Ivory Coast"},
            {"1", "🇯🇲", "جامايكا", "Jamaica"},
            {"81", "🇯🇵", "اليابان", "Japan"},
            {"44", "🇯🇪", "جيرسي", "Jersey"},
            {"7", "🇰🇿", "كازاخستان", "Kazakhstan"},
            {"254", "🇰🇪", "كينيا", "Kenya"},
            {"686", "🇰🇮", "كيريباتي", "Kiribati"},
            {"383", "🇽🇰", "كوسوفو", "Kosovo"},
            {"996", "🇰🇬", "قيرغيزستان", "Kyrgyzstan"},
            {"856", "🇱🇦", "لاوس", "Laos"},
            {"371", "🇱🇻", "لاتفيا", "Latvia"},
            {"266", "🇱🇸", "ليسوتو", "Lesotho"},
            {"231", "🇱🇷", "ليبيريا", "Liberia"},
            {"423", "🇱🇮", "ليختنشتاين", "Liechtenstein"},
            {"370", "🇱🇹", "ليتوانيا", "Lithuania"},
            {"352", "🇱🇺", "لوكسمبورغ", "Luxembourg"},
            {"853", "🇲🇴", "ماكاو س.", "Macau S.A.R."},
            {"261", "🇲🇬", "مدغشقر", "Madagascar"},
            {"265", "🇲🇼", "ملاوي", "Malawi"},
            {"60", "🇲🇾", "ماليزيا", "Malaysia"},
            {"960", "🇲🇻", "جزر المالديف", "Maldives"},
            {"223", "🇲🇱", "مالي", "Mali"},
            {"356", "🇲🇹", "مالطا", "Malta"},
            {"44", "🇮🇲", "رجل (جزيرة)", "Man (Isle of)"},
            {"692", "🇲🇭", "جزر مارشال", "Marshall Islands"},
            {"596", "🇲🇶", "مارتينيك", "Martinique"},
            {"222", "🇲🇷", "موريتانيا", "Mauritania"},
            {"230", "🇲🇺", "موريشيوس", "Mauritius"},
            {"262", "🇾🇹", "مايوت", "Mayotte"},
            {"52", "🇲🇽", "المكسيك", "Mexico"},
            {"691", "🇫🇲", "ميكرونيسيا", "Micronesia"},
            {"373", "🇲🇩", "مولدوفا", "Moldova"},
            {"377", "🇲🇨", "موناكو", "Monaco"},
            {"976", "🇲🇳", "منغوليا", "Mongolia"},
            {"382", "🇲🇪", "الجبل الأسود", "Montenegro"},
            {"1", "🇲🇸", "مونتسيرات", "Montserrat"},
            {"258", "🇲🇿", "موزمبيق", "Mozambique"},
            {"95", "🇲🇲", "ميانمار", "Myanmar"},
            {"264", "🇳🇦", "ناميبيا", "Namibia"},
            {"674", "🇳🇷", "ناورو", "Nauru"},
            {"977", "🇳🇵", "نيبال", "Nepal"},
            {"31", "🇳🇱", "هولندا", "Netherlands"},
            {"687", "🇳🇨", "كاليدونيا الجديدة", "New Caledonia"},
            {"64", "🇳🇿", "نيوزيلندا", "New Zealand"},
            {"505", "🇳🇮", "نيكاراغوا", "Nicaragua"},
            {"227", "🇳🇪", "النيجر", "Niger"},
            {"234", "🇳🇬", "نيجيريا", "Nigeria"},
            {"683", "🇳🇺", "نيو", "Niue"},
            {"672", "🇳🇫", "جزيرة نورفولك", "Norfolk Island"},
            {"850", "🇰🇵", "كوريا الشمالية", "North Korea"},
            {"389", "🇲🇰", "شمال مقدونيا", "North Macedonia"},
            {"1", "🇲🇵", "جزر ماريانا الشمالية", "Northern Mariana Islands"},
            {"47", "🇳🇴", "النرويج", "Norway"},
            {"92", "🇵🇰", "باكستان", "Pakistan"},
            {"680", "🇵🇼", "بالاو", "Palau"},
            {"507", "🇵🇦", "بنما", "Panama"},
            {"675", "🇵🇬", "بابوا غينيا الجديدة", "Papua New Guinea"},
            {"595", "🇵🇾", "باراجواي", "Paraguay"},
            {"51", "🇵🇪", "بيرو", "Peru"},
            {"63", "🇵🇭", "فيلبيني", "Philippines"},
            {"870", "🇵🇳", "جزيرة بيتكيرن", "Pitcairn Island"},
            {"48", "🇵🇱", "بولندا", "Poland"},
            {"351", "🇵🇹", "البرتغال", "Portugal"},
            {"1", "🇵🇷", "بورتوريكو", "Puerto Rico"},
            {"262", "🇷🇪", "جمع شمل", "Reunion"},
            {"40", "🇷🇴", "رومانيا", "Romania"},
            {"7", "🇷🇺", "روسيا", "Russia"},
            {"250", "🇷🇼", "رواندا", "Rwanda"},
            {"290", "🇸🇭", "سانت هيلانة", "Saint Helena"},
            {"1", "🇰🇳", "سانت كيتس ونيفيس", "Saint Kitts and Nevis"},
            {"1", "🇱🇨", "سانت لوسيا", "Saint Lucia"},
            {"508", "🇵🇲", "القديس بيير وميكلون", "Saint Pierre and Miquelon"},
            {"1", "🇻🇨", "القديس فنسنت وجرينادين", "Saint Vincent and the Grenadines"},
            {"590", "🇧🇱", "سان بارثيليمي", "Saint-Barthelemy"},
            {"590", "🇲🇫", "سان مارتن (الجزء الفرنسي)", "Saint-Martin (French part)"},
            {"685", "🇼🇸", "ساموا", "Samoa"},
            {"378", "🇸🇲", "سان مارينو", "San Marino"},
            {"239", "🇸🇹", "ساو تومي وبرينسيبي", "Sao Tome and Principe"},
            {"221", "🇸🇳", "السنغال", "Senegal"},
            {"381", "🇷🇸", "صربيا", "Serbia"},
            {"248", "🇸🇨", "سيشيل", "Seychelles"},
            {"232", "🇸🇱", "سيراليون", "Sierra Leone"},
            {"65", "🇸🇬", "سنغافورة", "Singapore"},
            {"1721", "🇸🇽", "سينت مارتن (الجزء الهولندي)", "Sint Maarten (Dutch part)"},
            {"421", "🇸🇰", "سلوفاكيا", "Slovakia"},
            {"386", "🇸🇮", "سلوفينيا", "Slovenia"},
            {"677", "🇸🇧", "جزر سليمان", "Solomon Islands"},
            {"252", "🇸🇴", "الصومال", "Somalia"},
            {"27", "🇿🇦", "جنوب أفريقيا", "South Africa"},
            {"500", "🇬🇸", "جنوب جورجيا", "South Georgia"},
            {"82", "🇰🇷", "كوريا الجنوبية", "South Korea"},
            {"211", "🇸🇸", "جنوب السودان", "South Sudan"},
            {"34", "🇪🇸", "إسبانيا", "Spain"},
            {"94", "🇱🇰", "سري لانكا", "Sri Lanka"},
            {"597", "🇸🇷", "سورينام", "Suriname"},
            {"47", "🇸🇯", "جزر سفالبارد وجان ماين", "Svalbard and Jan Mayen Islands"},
            {"46", "🇸🇪", "السويد", "Sweden"},
            {"41", "🇨🇭", "سويسرا", "Switzerland"},
            {"886", "🇹🇼", "تايوان", "Taiwan"},
            {"992", "🇹🇯", "طاجيكستان", "Tajikistan"},
            {"255", "🇹🇿", "تنزانيا", "Tanzania"},
            {"66", "🇹🇭", "تايلاند", "Thailand"},
            {"1", "🇧🇸", "جزر البهاما", "The Bahamas"},
            {"220", "🇬🇲", "غامبيا", "The Gambia"},
            {"670", "🇹🇱", "تيمور قراءة", "Timor-Leste"},
            {"228", "🇹🇬", "توغو", "Togo"},
            {"690", "🇹🇰", "توكيلاو", "Tokelau"},
            {"676", "🇹🇴", "تونغا", "Tonga"},
            {"1", "🇹🇹", "ترينيداد وتوباغو", "Trinidad and Tobago"},
            {"993", "🇹🇲", "تركمانستان", "Turkmenistan"},
            {"1", "🇹🇨", "جزر الأتراك وكايكوس", "Turks and Caicos Islands"},
            {"688", "🇹🇻", "توفالو", "Tuvalu"},
            {"256", "🇺🇬", "أوغندا", "Uganda"},
            {"380", "🇺🇦", "أوكرانيا", "Ukraine"},
            {"1", "🇺🇲", "الولايات المتحدة الجزر البعيدة الصغرى", "United States Minor Outlying Islands"},
            {"598", "🇺🇾", "أوروغواي", "Uruguay"},
            {"998", "🇺🇿", "أوزبكستان", "Uzbekistan"},
            {"678", "🇻🇺", "فانواتو", "Vanuatu"},
            {"379", "🇻🇦", "ولاية مدينة الفاتيكان (الكرسي الرسولي)", "Vatican City State (Holy See)"},
            {"58", "🇻🇪", "فنزويلا", "Venezuela"},
            {"84", "🇻🇳", "فيتنام", "Vietnam"},
            {"1", "🇻🇬", "جزر فيرجن (البريطانية)", "Virgin Islands (British)"},
            {"1", "🇻🇮", "جزر فيرجن (الولايات المتحدة)", "Virgin Islands (US)"},
            {"681", "🇼🇫", "جزر واليس وفوتونا", "Wallis and Futuna Islands"},
            {"212", "🇪🇭", "الصحراء الغربية", "Western Sahara"},
            {"260", "🇿🇲", "زامبيا", "Zambia"},
            {"263", "🇿🇼", "زيمبابوي", "Zimbabwe"},
    };

    private String s(String ar, String en) { return Lang.isEn(a) ? en : ar; }
    private TextView loginTabEmail, loginTabPhone, loginHint;
    private ImageView captchaView;
    private TextView manualCodeBtn;
    private FrameLayout captchaBox;
    private final List<String[]> pendingEntries = new ArrayList<>();
    static final int REQ_M3U = 4711;

    /** Rows from the Links tab (name, url) kept until the upload is confirmed. */
    void addPendingEntries(List<String[]> rows) {
        pendingEntries.clear();
        if (rows != null) for (String[] r : rows) {
            if (r == null || r.length < 2) continue;
            String u = r[1] == null ? "" : r[1].trim();
            String n = r[0] == null ? "" : r[0].trim();
            if (!u.startsWith("http")) continue;
            if (n.isEmpty()) n = u;
            pendingEntries.add(new String[]{n, u});
        }
    }

    void uploadLinks(List<String[]> rows, List<String> fromLists) {
        addPendingEntries(rows);
        confirmSync();
    }

    /** Opens the phone's file picker for an M3U file. */
    void pickM3u() {
        try {
            android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(android.content.Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            a.startActivityForResult(i, REQ_M3U);
        } catch (Throwable t) {
            toast(s("تعذر فتح ملفات الجهاز", "Couldn't open the file picker"));
        }
    }

    void onPickedM3u(android.net.Uri uri) {
        if (uri == null) return;
        try (java.io.InputStream in = a.getContentResolver().openInputStream(uri)) {
            if (in == null) return;
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0 && bo.size() < 2 * 1024 * 1024) bo.write(buf, 0, n);
            String text = bo.toString("UTF-8");
            List<String[]> rows = new ArrayList<>();
            String pendingName = "";
            for (String line : text.split("\r?\n")) {
                String t = line.trim();
                if (t.isEmpty()) continue;
                if (t.startsWith("#EXTINF")) {
                    int comma = t.lastIndexOf(',');
                    pendingName = comma >= 0 && comma + 1 < t.length() ? t.substring(comma + 1).trim() : "";
                } else if (t.startsWith("http")) {
                    rows.add(new String[]{pendingName.isEmpty() ? t : pendingName, t});
                    pendingName = "";
                }
            }
            addPendingEntries(rows);
            if (pendingEntries.isEmpty()) {
                toast(s("ما لقيت روابط في الملف", "No links found in the file"));
            }
            render();
            if (!pendingEntries.isEmpty()) confirmSync();
        } catch (Throwable t) {
            toast(s("تعذر قراءة الملف", "Couldn't read the file"));
        }
    }
    private com.google.mlkit.vision.text.TextRecognizer capOcr;
    private TextView captchaMessage, loginError;
    private String captchaUuid = "";
    private boolean loadingCaptcha;

    private List<MangoClient.Device> devices = new ArrayList<>();
    private boolean loadingDevices, devicesLoaded;
    private String devicesError = "";
    private MangoClient.Device currentDevice;
    private boolean multiSelect;
    private boolean resetScrollNext;
    private final java.util.Set<String> selectedIds = new java.util.HashSet<>();

    private List<MangoClient.AudioItem> audios = new ArrayList<>();
    private boolean loadingAudios, channelsLoaded;
    private String channelsError = "";

    private volatile boolean workStop;
    private AlertDialog workDialog;
    private TextView workText;

    MangoTab(Activity a, YamanSession session, boolean dark) {
        this.a = a;
        this.session = session;
        this.dark = dark;
        this.token = prefs().getString("mango_token", "");
    }

    private int cBg() { return MainActivity.BG; }
    private int cCard() { return MainActivity.CARD; }
    private int cText() { return MainActivity.TXT; }
    private int cDim() { return MainActivity.DIM; }
    private int cLine() { return MainActivity.LINE; }
    private int cField() { return MainActivity.CARD; }
    private int ACCENT = MainActivity.ORANGE;
    private static final int ACCENT2 = 0xFFE8B37A, RED = 0xFFE5322D;

    private int dp(int v) { return Ui.dp(a, v); }
    private SharedPreferences prefs() { return a.getSharedPreferences("yamanfm", Activity.MODE_PRIVATE); }
    private void toast(String s) { Toast.makeText(a, s, Toast.LENGTH_SHORT).show(); }

    private TextView tv(String s, int color, float sp, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextColor(color);
        Ui.textSize(t, sp);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable box(int color, int radDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radDp));
        return g;
    }

    private GradientDrawable borderBox(int stroke, int bg, int strokeDp, int radDp) {
        GradientDrawable g = box(bg, radDp);
        g.setStroke(dp(strokeDp), stroke);
        return g;
    }

    private GradientDrawable gradient(int c1, int c2, int radDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{c1, c2});
        g.setCornerRadius(dp(radDp));
        return g;
    }

    private LinearLayout.LayoutParams blockLp(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(topDp), 0, 0);
        return lp;
    }

    // ---------------------------------------------------------------- 1.5.08: same choices as the Links tab
    private LinksExport.Content mangoContent() {
        String n = prefs().getString("mango_content_name", LinksExport.Content.FOX.name());
        try { return LinksExport.Content.valueOf(n); } catch (Exception e) { return LinksExport.Content.FOX; }
    }

    private int mangoProc() {
        return prefs().getInt("mango_proc", LinksExport.PROC_ALL) == LinksExport.PROC_ALI
                ? LinksExport.PROC_ALI : LinksExport.PROC_ALL;
    }

    private View dot(boolean on) {
        FrameLayout f = new FrameLayout(a);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(0x00000000);
        ring.setStroke(dp(2), on ? ACCENT : cDim());
        f.setBackground(ring);
        if (on) {
            View d = new View(a);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(ACCENT);
            d.setBackground(g);
            f.addView(d, new FrameLayout.LayoutParams(dp(12), dp(12), Gravity.CENTER));
        }
        return f;
    }

    private View optionRow(String label, boolean selected, Runnable onClick) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(Lang.isEn(a) ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
        row.setBackground(borderBox(selected ? ACCENT : cLine(), selected ? cField() : cCard(), selected ? 2 : 1, 14));
        row.setPadding(dp(14), 0, dp(14), 0);
        row.setClickable(true);
        row.setFocusable(true);
        TextView t = tv(label, cText(), 15f, true);
        t.setGravity(Gravity.CENTER);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(dot(selected), new LinearLayout.LayoutParams(dp(22), dp(22)));
        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    // ---------------------------------------------------------------- build

    void build(LinearLayout parent) {
        parent.setBackgroundColor(cBg());
        parent.removeAllViews();
        scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(dp(18), dp(20), dp(18), dp(40));
        scroll.addView(content, new FrameLayout.LayoutParams(-1, -2));
        parent.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        render();
    }

    private void render() {
        if (content == null) return;
        int keepY = resetScrollNext || scroll == null ? 0 : scroll.getScrollY();
        resetScrollNext = false;
        content.removeAllViews();
        if (token == null || token.trim().isEmpty()) {
            showLogin();
        } else if (currentDevice != null) {
            showDevice();
        } else {
            showDevices();
        }
        if (scroll != null) scroll.post(() -> scroll.scrollTo(0, keepY));
    }

    private void header(String title, String subtitle) {
        TextView t = tv(title, cText(), 23, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(8), 0, 0);
        content.addView(t);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = tv(subtitle, cDim(), 13.5f, false);
            s.setGravity(Gravity.CENTER);
            s.setPadding(dp(6), dp(6), dp(6), 0);
            content.addView(s);
        }
        View gap = new View(a);
        content.addView(gap, new LinearLayout.LayoutParams(1, dp(14)));
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(borderBox(cLine(), cCard(), 1, 20));
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        return c;
    }

    private TextView primaryButton(String label, float sp, int heightDp) {
        TextView v = tv(label, 0xFFFFFFFF, sp, true);
        v.setGravity(Gravity.CENTER);
        v.setClickable(true);
        v.setFocusable(true);
        v.setPadding(dp(14), dp(12), dp(14), dp(12));
        v.setBackground(gradient(ACCENT, ACCENT2, 20));
        v.setMinHeight(dp(heightDp));
        return v;
    }

    private TextView pill(String label, int color) {
        TextView v = tv(label, color, 13, true);
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        v.setClickable(true);
        v.setFocusable(true);
        v.setPadding(dp(14), dp(9), dp(14), dp(9));
        v.setBackground(borderBox(cLine(), cCard(), 1, 18));
        return v;
    }

    private EditText field(LinearLayout parent, String hint, int inputType, int imeOptions) {
        EditText e = new EditText(a);
        e.setHint(hint);
        e.setHintTextColor(cDim());
        e.setTextColor(cText());
        Ui.textSize(e, 15f);
        e.setSingleLine(true);
        e.setGravity(Gravity.CENTER_VERTICAL);
        e.setIncludeFontPadding(true);
        e.setInputType(inputType);
        e.setImeOptions(imeOptions);
        e.setBackground(borderBox(cLine(), cField(), 1, 14));
        e.setPadding(dp(14), dp(14), dp(14), dp(14));
        e.setMinHeight(dp(54));
        e.setSaveEnabled(false);
        e.setContentDescription(hint);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(12), 0, 0);
        parent.addView(e, lp);
        return e;
    }

    // ---------------------------------------------------------------- login

    private void showLogin() {
        header(s("مانجو", "Mango"), s("سجّل دخولك واختر جهازك", "Sign in and pick your device"));

        LinearLayout c = card();
        content.addView(c, new LinearLayout.LayoutParams(-1, -2));

        // 1.5.35: the repeated brand title and welcome line inside the card were removed — the card starts with the tabs.

        // Two tabs: e-mail on the right, phone number on the left.
        LinearLayout tabs = new LinearLayout(a);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setLayoutDirection(Lang.isEn(a) ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
        loginTabPhone = tv(s("رقم الهاتف", "Phone number"), cText(), 14.5f, true);
        loginTabPhone.setGravity(Gravity.CENTER);
        loginTabPhone.setPadding(0, dp(10), 0, dp(10));
        loginTabEmail = tv(s("البريد الإلكتروني", "Email"), cText(), 14.5f, true);
        loginTabEmail.setGravity(Gravity.CENTER);
        loginTabEmail.setPadding(0, dp(10), 0, dp(10));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1);
        tabs.addView(loginTabPhone, tp);
        LinearLayout.LayoutParams te = new LinearLayout.LayoutParams(0, -2, 1);
        te.setMarginStart(dp(6));
        tabs.addView(loginTabEmail, te);
        c.addView(tabs, new LinearLayout.LayoutParams(-1, -2));
        loginTabPhone.setOnClickListener(v -> setLoginMode(true));
        loginTabEmail.setOnClickListener(v -> setLoginMode(false));

        loginHint = tv(s("اختر البريد الإلكتروني أو رقم الهاتف لحساب مانجو ثم أدخل بيانات حسابك",
                "Choose your e-mail or phone number for the MetaMango account, then enter your details"), cDim(), 12f, false);
        loginHint.setGravity(Gravity.CENTER);
        loginHint.setPadding(dp(4), dp(8), dp(4), dp(4));
        c.addView(loginHint, new LinearLayout.LayoutParams(-1, -2));

        // The country code selector is independent of the exact text entered in the phone field.
        LinearLayout phoneRow = new LinearLayout(a);
        phoneRow.setOrientation(LinearLayout.HORIZONTAL);
        phoneRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        phoneRow.setGravity(Gravity.CENTER_VERTICAL);
        phoneCodeBtn = tv("", cText(), 16f, true);
        refreshCountryPickerLabel();
        phoneCodeBtn.setGravity(Gravity.CENTER);
        phoneCodeBtn.setMinimumWidth(dp(48));
        phoneCodeBtn.setMinHeight(dp(54));
        phoneCodeBtn.setPadding(dp(9), dp(8), dp(9), dp(8));
        phoneCodeBtn.setBackground(borderBox(cLine(), cField(), 1, 14));
        phoneCodeBtn.setOnClickListener(v -> pickCountryCode());
        LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(-2, -2);
        cblp.setMarginEnd(dp(8));
        phoneRow.addView(phoneCodeBtn, cblp);

        emailField = new EditText(a);
        emailField.setHintTextColor(cDim());
        emailField.setTextColor(cText());
        Ui.textSize(emailField, 15f);
        emailField.setSingleLine(true);
        emailField.setGravity(Gravity.CENTER_VERTICAL);
        emailField.setIncludeFontPadding(true);
        emailField.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        emailField.setBackground(borderBox(cLine(), cField(), 1, 14));
        emailField.setPadding(dp(14), dp(14), dp(14), dp(14));
        emailField.setMinHeight(dp(54));
        emailField.setSaveEnabled(false);
        LinearLayout.LayoutParams efp = new LinearLayout.LayoutParams(0, -2, 1);
        phoneRow.addView(emailField, efp);
        LinearLayout.LayoutParams phoneRowParams = new LinearLayout.LayoutParams(-1, -2);
        phoneRowParams.topMargin = dp(12);
        c.addView(phoneRow, phoneRowParams);

        passField = field(c, s("كلمة المرور", "Password"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD,
                EditorInfo.IME_ACTION_NEXT);
        codeField = field(c, s("رمز التحقق", "Verification code"), InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_DONE);
        codeField.setVisibility(View.GONE);

        captchaBox = new FrameLayout(a);
        captchaBox.setBackground(borderBox(cLine(), cField(), 1, 14));
        captchaBox.setClickable(true);
        captchaBox.setFocusable(true);
        captchaBox.setContentDescription(s("اضغط على الصورة لتحديث رمز التحقق", "Tap the image to refresh the code"));
        captchaBox.setOnClickListener(v -> loadCaptcha());
        LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(-1, dp(84));
        cbp.setMargins(0, dp(12), 0, 0);
        c.addView(captchaBox, cbp);
        captchaBox.setVisibility(View.GONE);

        captchaView = new ImageView(a);
        captchaView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int cp = dp(8);
        captchaView.setPadding(cp, cp, cp, cp);
        captchaView.setVisibility(View.INVISIBLE);
        captchaBox.addView(captchaView, new FrameLayout.LayoutParams(-1, -1));

        captchaMessage = tv(s(s("جارٍ تحميل صورة التحقق…", "Loading verification image…"), "Loading verification image…"), cDim(), 12.5f, false);
        captchaMessage.setGravity(Gravity.CENTER);
        captchaBox.addView(captchaMessage, new FrameLayout.LayoutParams(-1, -1));

        loginError = tv(loginErrorText, RED, 12.5f, false);
        loginError.setGravity(Gravity.CENTER);
        loginError.setMaxLines(3);
        loginError.setEllipsize(TextUtils.TruncateAt.END);
        loginError.setPadding(dp(2), dp(10), dp(2), 0);
        loginError.setVisibility(loginErrorText.isEmpty() ? View.GONE : View.VISIBLE);
        c.addView(loginError, new LinearLayout.LayoutParams(-1, -2));
        manualCodeBtn = tv(s("كتابة الرمز يدوياً", "Type the code manually"), cDim(), 12.5f, true);
        manualCodeBtn.setGravity(Gravity.CENTER);
        manualCodeBtn.setPadding(dp(8), dp(10), dp(8), dp(4));
        manualCodeBtn.setOnClickListener(v -> showManualCode());
        c.addView(manualCodeBtn, new LinearLayout.LayoutParams(-1, -2));

        TextView signIn = primaryButton(s("تسجيل الدخول", "Sign in"), 16.5f, 52);
        c.addView(signIn, blockLp(14));
        signIn.setOnClickListener(v -> submitLogin(signIn));

        codeField.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                submitLogin(signIn);
                return true;
            }
            return false;
        });
        setLoginMode(false);
        loadCaptcha();
        detectCountryFromIp();
    }

    private final android.util.LruCache<String, android.graphics.Bitmap> countryFlags =
            new android.util.LruCache<>(36);

    private android.graphics.Bitmap countryFlag(String iso) {
        android.graphics.Bitmap bitmap = countryFlags.get(iso);
        if (bitmap != null) return bitmap;
        try (java.io.InputStream in = a.getAssets().open("mango_flags/" + iso.toLowerCase(java.util.Locale.ROOT) + ".png")) {
            bitmap = android.graphics.BitmapFactory.decodeStream(in);
            if (bitmap != null) countryFlags.put(iso, bitmap);
        } catch (java.io.IOException ignored) { }
        return bitmap;
    }

    private static String flagIso(String flag) {
        try {
            if (flag == null || flag.length() < 4) return "";
            int a = Character.codePointAt(flag, 0);
            int b = Character.codePointAt(flag, 2);
            if (a >= 0x1F1E6 && a <= 0x1F1FF && b >= 0x1F1E6 && b <= 0x1F1FF) {
                return "" + (char) ('A' + (a - 0x1F1E6)) + (char) ('A' + (b - 0x1F1E6));
            }
        } catch (Throwable ignored) { }
        return "";
    }

    private static String shortCountry(String name, boolean en) {
        if (name == null) return "";
        String n = name.trim();
        if ("المملكة العربية السعودية".equals(n)) return "السعودية";
        if ("الإمارات العربية المتحدة".equals(n)) return "الإمارات";
        if ("الولايات المتحدة".equals(n)) return "أمريكا";
        if ("المملكة المتحدة".equals(n)) return "بريطانيا";
        int max = en ? 22 : 18;
        if (n.length() > max) {
            int sp = n.lastIndexOf(' ', max);
            if (sp > 6) n = n.substring(0, sp) + "…";
            else n = n.substring(0, max - 1) + "…";
        }
        return n;
    }

    private void pickCountryCode() {
        final boolean en = Lang.isEn(a);
        final String[] labels = new String[COUNTRIES.length];
        final String[] isos = new String[COUNTRIES.length];
        android.text.BidiFormatter bidi = android.text.BidiFormatter.getInstance(!en);
        for (int i = 0; i < COUNTRIES.length; i++) {
            isos[i] = flagIso(COUNTRIES[i][1]);
            String dial = bidi.unicodeWrap("+" + COUNTRIES[i][0], android.text.TextDirectionHeuristics.LTR);
            labels[i] = dial + "  " + shortCountry(en ? COUNTRIES[i][3] : COUNTRIES[i][2], en);
        }
        android.widget.ListView lv = new android.widget.ListView(a);
        lv.setLayoutDirection(en ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
        lv.setBackgroundColor(cCard());
        lv.setAdapter(new android.widget.BaseAdapter() {
            @Override public int getCount() { return COUNTRIES.length; }
            @Override public Object getItem(int position) { return COUNTRIES[position]; }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View convertView, android.view.ViewGroup parent) {
                LinearLayout row;
                if (convertView instanceof LinearLayout) {
                    row = (LinearLayout) convertView;
                } else {
                    row = new LinearLayout(a);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setLayoutDirection(en ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
                    row.setPadding(dp(20), dp(12), dp(20), dp(12));
                    android.widget.ImageView flag = new android.widget.ImageView(a);
                    flag.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
                    flag.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                    flag.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    row.addView(flag, new LinearLayout.LayoutParams(dp(36), dp(26)));
                    row.addView(new View(a), new LinearLayout.LayoutParams(dp(10), 1));
                    TextView label = tv("", cText(), 17f, true);
                    label.setTextDirection(en ? View.TEXT_DIRECTION_LTR : View.TEXT_DIRECTION_RTL);
                    label.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                    label.setMaxLines(1);
                    label.setEllipsize(TextUtils.TruncateAt.END);
                    row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
                }
                ((android.widget.ImageView) row.getChildAt(0)).setImageBitmap(countryFlag(isos[position]));
                ((TextView) row.getChildAt(2)).setText(labels[position]);
                return row;
            }
        });
        AlertDialog dlg = new AlertDialog.Builder(a)
                .setTitle(s("اختر مفتاح الدولة", "Choose country code"))
                .setView(lv)
                .create();
        lv.setOnItemClickListener((parent, view, which, id) -> {
            manualCountry = true;
            applyCountry(isoCountryIndex(isos[which]));
            if (loginErrorText.equals(countryRequiredText())) setLoginError("");
            dlg.dismiss();
        });
        dlg.show();
    }

    private String countryRequiredText() {
        return s("اختر مفتاح الدولة أولاً", "Choose your country code first");
    }

    private void refreshCountryPickerLabel() {
        if (phoneCodeBtn == null) return;
        String caption = phoneCode.isEmpty() ? s("اختر", "Choose") : phoneIso + " +" + phoneCode;
        phoneCodeBtn.setText(caption);
        phoneCodeBtn.setContentDescription(s("اختيار مفتاح الدولة", "Choose country code")
                + (phoneCode.isEmpty() ? "" : " (" + phoneIso + " +" + phoneCode + ")"));
    }

    static int isoCountryIndex(String rawIso) {
        String iso = rawIso == null ? "" : rawIso.trim().toUpperCase(java.util.Locale.ROOT);
        if (!iso.matches("[A-Z]{2}")) return -1;
        for (int i = 0; i < COUNTRIES.length; i++) if (iso.equals(flagIso(COUNTRIES[i][1]))) return i;
        return -1;
    }

    private void applyCountry(int i) {
        phoneIso = i < 0 ? "" : flagIso(COUNTRIES[i][1]);
        phoneCode = i < 0 ? "" : COUNTRIES[i][0];
        refreshCountryPickerLabel();
    }

    // Called on the UI thread by the existing home public-IP lookup.
    /** Detects the listener's country from their IP (like Fox) and fills the dial code. */
    private void detectCountryFromIp() {
        new Thread(() -> {
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL("http://ip-api.com/json/?fields=countryCode").openConnection();
                c.setConnectTimeout(6000); c.setReadTimeout(6000);
                java.io.InputStream in = c.getInputStream();
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[1024]; int n;
                while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                in.close();
                String body = bo.toString("UTF-8");
                int i = body.indexOf("countryCode");
                if (i < 0) return;
                int q1 = body.indexOf('"', body.indexOf(':', i));
                int q2 = q1 >= 0 ? body.indexOf('"', q1 + 1) : -1;
                if (q1 < 0 || q2 < 0) return;
                final String iso = body.substring(q1 + 1, q2).trim().toUpperCase(java.util.Locale.US);
                if (iso.length() == 2) postUi(() -> { if (phoneIso == null || phoneIso.isEmpty()) setDetectedCountry(iso); });
            } catch (Throwable ignored) {}
        }).start();
    }

    void setDetectedCountry(String iso) {
        if (manualCountry || closed) return;
        int found = isoCountryIndex(iso);
        applyCountry(found);
        if (found >= 0 && loginErrorText.equals(countryRequiredText())) setLoginError("");
    }

    String manualCountryIso() { return manualCountry ? phoneIso : ""; }

    void restoreManualCountry(String iso) {
        int found = isoCountryIndex(iso);
        if (found < 0) return;
        manualCountry = true;
        applyCountry(found);
    }

    /** Switches the account field between phone number and e-mail. */
    private void setLoginMode(boolean phone) {
        loginPhone = phone;
        if (emailField != null) {
            emailField.setHint(phone ? s("رقم الهاتف", "Phone number") : s("البريد الإلكتروني", "Email address"));
            if (phone) {
                // Use the phone keyboard without a dial-string filter that would alter pasted text.
                emailField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                emailField.setRawInputType(InputType.TYPE_CLASS_PHONE);
            } else {
                emailField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            }
        }
        if (phoneCodeBtn != null) phoneCodeBtn.setVisibility(phone ? View.VISIBLE : View.GONE);
        if (loginHint != null) loginHint.setText(phone
                ? s("اختر مفتاح الدولة واكتب رقمك كما هو، بما فيه صفر البداية إن وجد.",
                    "Choose your country code and enter your phone number as written, including any leading zero.")
                : s("اختر البريد الإلكتروني أو رقم الهاتف لحساب مانجو ثم أدخل بيانات حسابك",
                    "Choose your e-mail or phone number for the MetaMango account, then enter your details"));
        int offBg = cField();
        if (loginTabPhone != null) {
            if (phone) loginTabPhone.setBackground(gradient(ACCENT, ACCENT2, 14));
            else loginTabPhone.setBackground(borderBox(cLine(), offBg, 1, 14));
            loginTabPhone.setTextColor(phone ? 0xFFFFFFFF : cText());
        }
        if (loginTabEmail != null) {
            if (!phone) loginTabEmail.setBackground(gradient(ACCENT, ACCENT2, 14));
            else loginTabEmail.setBackground(borderBox(cLine(), offBg, 1, 14));
            loginTabEmail.setTextColor(!phone ? 0xFFFFFFFF : cText());
        }
    }

    /** Reads the code image with Google ML Kit on the device, as the Anis app does. */
    private void showManualCode() {
        if (captchaBox != null) captchaBox.setVisibility(View.VISIBLE);
        if (captchaView != null) captchaView.setVisibility(View.VISIBLE);
        if (captchaMessage != null) captchaMessage.setVisibility(View.INVISIBLE);
        if (codeField != null) { codeField.setVisibility(View.VISIBLE); codeField.requestFocus(); }
        if (manualCodeBtn != null) manualCodeBtn.setVisibility(View.GONE);
    }

    private void autoReadCaptcha(final android.graphics.Bitmap bm) {
        if (bm == null) return;
        try {
            if (capOcr == null) capOcr = com.google.mlkit.vision.text.TextRecognition.getClient(
                    com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS);
            final com.google.mlkit.vision.common.InputImage in = com.google.mlkit.vision.common.InputImage.fromBitmap(bm, 0);
            capOcr.process(in).addOnSuccessListener(v -> {
                String t = v.getText() == null ? "" : v.getText();
                String clean = t.replaceAll("[^A-Za-z0-9]", "").toUpperCase(java.util.Locale.US);
                if (clean.isEmpty()) {
                    postUi(() -> { if (manualCodeBtn != null) manualCodeBtn.setVisibility(View.VISIBLE); });
                } else {
                    postUi(() -> { if (codeField != null && codeField.getText().toString().trim().isEmpty()) codeField.setText(clean); });
                }
            }).addOnFailureListener(e ->
                postUi(() -> { if (manualCodeBtn != null) manualCodeBtn.setVisibility(View.VISIBLE); }));
        } catch (Throwable t) {
            postUi(() -> { if (manualCodeBtn != null) manualCodeBtn.setVisibility(View.VISIBLE); });
        }
    }

    private void loadCaptcha() {
        if (loadingCaptcha) return;
        loadingCaptcha = true;
        captchaUuid = "";
        if (captchaMessage != null) {
            captchaMessage.setVisibility(View.VISIBLE);
            captchaMessage.setText(s("جارٍ تحميل صورة التحقق…", "Loading verification image…"));
        }
        if (captchaView != null) captchaView.setVisibility(View.INVISIBLE);
        io.execute(() -> {
            try {
                MangoClient.Captcha c = MangoClient.fetchCaptcha();
                Bitmap bmp = BitmapFactory.decodeByteArray(c.image, 0, c.image.length);
                postUi(() -> {
                    loadingCaptcha = false;
                    captchaUuid = c.uuid;
                    if (captchaView != null && bmp != null && captchaView.getParent() != null) {
                        captchaView.setImageBitmap(bmp);
                        autoReadCaptcha(bmp);
                        if (captchaMessage != null) { captchaMessage.setVisibility(View.VISIBLE); captchaMessage.setText(s("جارٍ قراءة رمز التحقق...", "Reading the verification code...")); }
                    } else if (captchaMessage != null) {
                        captchaMessage.setVisibility(View.VISIBLE);
                        captchaMessage.setText(s("اضغط على الصورة لتحديث رمز التحقق", "Tap the image to refresh the verification code"));
                    }
                });
            } catch (Exception e) {
                postUi(() -> {
                    loadingCaptcha = false;
                    captchaUuid = "";
                    if (captchaView != null) captchaView.setVisibility(View.INVISIBLE);
                    if (captchaMessage != null) {
                        captchaMessage.setVisibility(View.VISIBLE);
                        captchaMessage.setText(s("تعذّر تحميل صورة التحقق. اضغط على الصورة لإعادة المحاولة", "Could not load the verification image. Tap the image to try again"));
                    }
                });
            }
        });
    }

    private void setLoginError(String msg) {
        loginErrorText = msg == null ? "" : msg;
        if (loginError != null) {
            loginError.setText(loginErrorText);
            loginError.setVisibility(loginErrorText.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }

    static String loginIdentifier(CharSequence entry, String selectedCountryCode) {
        // Restore Mango's existing country-code separator without altering the subscriber field.
        return selectedCountryCode == null ? entry.toString().trim() : selectedCountryCode + "-" + entry;
    }

    private void submitLogin(TextView btn) {
        if (btn == null || emailField == null) return;
        final boolean phone = loginPhone;
        if (phone && phoneCode.isEmpty()) {
            setLoginError(countryRequiredText());
            return;
        }
        final String entry = emailField.getText().toString();
        final String account = loginIdentifier(entry, phone ? phoneCode : null);
        final String pass = passField.getText().toString();
        final String code = codeField.getText().toString().trim();
        if (entry.trim().isEmpty()) { setLoginError(phone ? s("أدخل رقم الهاتف أولاً", "Enter your phone number first") : s("أدخل البريد الإلكتروني أولاً", "Enter your e-mail first")); return; }
        if (pass.isEmpty()) { setLoginError(s("أدخل كلمة المرور أولاً", "Enter your password first")); return; }
        if (code.isEmpty()) { setLoginError(s("أدخل رمز التحقق أولاً", "Enter the verification code first")); return; }
        if (captchaUuid.isEmpty()) {
            setLoginError(s("صورة التحقق غير جاهزة. حدّث الصورة ثم أعد المحاولة", "The verification image is not ready. Refresh it and try again"));
            loadCaptcha();
            return;
        }
        final String uuid = captchaUuid;
        setLoginError("");
        btn.setEnabled(false);
        btn.setText(s("جارٍ تسجيل الدخول…", "Signing in…"));
        io.execute(() -> {
            try {
                final String newToken = phone
                        ? MangoClient.loginWithPhone(account, pass, code, uuid)
                        : MangoClient.loginWithPassword(account, pass, code, uuid);
                final List<MangoClient.Device> list = MangoClient.fetchDevices(newToken);
                postUi(() -> {
                    passField.setText("");
                    codeField.setText("");
                    token = newToken;
                    prefs().edit().putString("mango_token", token).apply();
                    devices = list;
                    devicesLoaded = true;
                    devicesError = "";
                    currentDevice = null;
        resetScrollNext = true;
                    resetScrollNext = true;
                    toast(s("تم تسجيل الدخول بنجاح", "Signed in successfully"));
                    render();
                });
            } catch (Exception e) {
                postUi(() -> {
                    btn.setEnabled(true);
                    btn.setText(s("تسجيل الدخول", "Sign in"));
                    setLoginError(describeLogin(e, phone));
                    captchaUuid = "";
                    loadCaptcha();
                });
            }
        });
    }

    private void logout() {
        final String old = token;
        token = "";
        prefs().edit().remove("mango_token").apply();
        devices = new ArrayList<>();
        devicesLoaded = false;
        devicesError = "";
        currentDevice = null;
        resetScrollNext = true;
        audios = new ArrayList<>();
        channelsLoaded = false;
        render();
        if (old != null && !old.isEmpty()) io.execute(() -> MangoClient.logout(old));
    }

    // ---------------------------------------------------------------- devices

    private String deviceName(MangoClient.Device d) {
        if (d == null) return s("جهاز مانجو", "Mango device");
        String n = d.displayName();
        if (n == null || n.trim().isEmpty() || "Receiver".equals(n)) return s("جهاز مانجو", "Mango device");
        return n;
    }

    private void showDevices() {
        if (!devices.isEmpty()) devicesLoaded = true;
        header(s("مانجو", "Mango"), s("اختر جهازك لإضافة الصوتيات من ملف M3U", "Pick your device to add audios from an M3U file"));

        LinearLayout actions = new LinearLayout(a);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        TextView refresh = pill(s("تحديث", "Refresh"), cText());
        refresh.setOnClickListener(v -> loadDevices());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, -2);
        rlp.setMargins(0, 0, dp(10), 0);
        actions.addView(refresh, rlp);
        TextView out = pill(s("تسجيل الخروج", "Sign out"), RED);
        out.setOnClickListener(v -> logout());
        actions.addView(out);
        content.addView(actions);

        if (loadingDevices && !devicesLoaded) {
            content.addView(loadingPanel(s("جارٍ تحميل الأجهزة…", "Loading devices…")), blockLp(14));
            return;
        }
        if (!devicesError.isEmpty()) {
            LinearLayout p = card();
            TextView msg = tv(devicesError, RED, 13.5f, false);
            msg.setGravity(Gravity.CENTER);
            p.addView(msg);
            TextView retry = primaryButton(s("إعادة المحاولة", "Try again"), 15f, 46);
            retry.setOnClickListener(v -> loadDevices());
            p.addView(retry, blockLp(12));
            content.addView(p, blockLp(14));
            return;
        }
        if (devices.isEmpty()) {
            LinearLayout p = card();
            TextView msg = tv(s("لا توجد أجهزة في حسابك", "No devices on your account"), cDim(), 13.5f, false);
            msg.setGravity(Gravity.CENTER);
            p.addView(msg);
            content.addView(p, blockLp(14));
            return;
        }
        for (final MangoClient.Device d : devices) {
            LinearLayout c = card();
            c.setClickable(true);
            c.setFocusable(true);
            // 1.6.16: the whole card is one tap target (children never take the click) and the
            // device screen opens at once while its audios load in the background.
            c.setClickable(true);
            c.setFocusable(true);
            c.setOnClickListener(v -> {
                currentDevice = d;
                resetScrollNext = true;
                audios = new ArrayList<>();
                channelsLoaded = false;
                channelsError = "";
                loadAudios();
                render();
            });
            TextView name = tv(deviceName(d), cText(), 17, true);
            name.setGravity(Gravity.CENTER);
            name.setClickable(false);
            name.setFocusable(false);
            c.addView(name);
            TextView sn = tv(s("الرقم التسلسلي: ", "Serial: ") + (d.stbId == null ? "" : d.stbId.trim()), cDim(), 12.5f, false);
            sn.setGravity(Gravity.CENTER);
            sn.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            sn.setPadding(0, dp(4), 0, 0);
            sn.setClickable(false);
            sn.setFocusable(false);
            c.addView(sn);
            content.addView(c, blockLp(12));
        }
        // 1.5.25: «ستلايت» — add a satellite receiver to the account by its serial number.
        LinearLayout sat = card();
        sat.setClickable(true);
        sat.setFocusable(true);
        sat.setOnClickListener(v -> addSatelliteDialog());
        TextView satName = tv(s("ستلايت", "Satellite"), cText(), 17, true);
        satName.setGravity(Gravity.CENTER);
        sat.addView(satName);
        TextView satSub = tv(s("إضافة جهاز ستلايت جديد إلى حسابك", "Add a new satellite receiver to your account"), cDim(), 12.5f, false);
        satSub.setGravity(Gravity.CENTER);
        satSub.setPadding(0, dp(4), 0, 0);
        sat.addView(satSub);
        content.addView(sat, blockLp(12));
        // 1.6.16: load once — re-rendering after a fetch used to start another fetch in a loop.
        if (!loadingDevices && !devicesLoaded) loadDevices();
    }

    private void addSatelliteDialog() {
        final EditText snBox = new EditText(a);
        snBox.setHint(s("الرقم التسلسلي للستلايت", "Satellite serial number"));
        snBox.setTextDirection(View.TEXT_DIRECTION_LTR);
        final EditText codeBox = new EditText(a);
        codeBox.setHint(s("كود التحقق", "Verification code"));
        codeBox.setTextDirection(View.TEXT_DIRECTION_LTR);
        final EditText nameBox = new EditText(a);
        nameBox.setHint(s("الاسم (اختياري)", "Name (optional)"));
        nameBox.setText(s("ستلايت", "Satellite"));
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(8), dp(18), 0);
        box.addView(snBox);
        box.addView(codeBox);
        box.addView(nameBox);
        new AlertDialog.Builder(a)
                .setTitle(s("إضافة جهاز ستلايت", "Add satellite device"))
                .setView(box)
                .setNegativeButton(s("إلغاء", "Cancel"), null)
                .setPositiveButton(s("إضافة", "Add"), (d, w) -> {
                    final String sn = snBox.getText().toString().trim();
                    final String nm = nameBox.getText().toString().trim();
                    final String cc = codeBox.getText().toString().trim();
                    if (sn.isEmpty()) { toast(s("أدخل الرقم التسلسلي", "Enter the serial number")); return; }
                    if (cc.isEmpty()) { toast(s("أدخل كود التحقق", "Enter the verification code")); return; }
                    io.execute(() -> {
                        try {
                            MangoClient.addDevice(token, sn, cc, nm.isEmpty() ? s("ستلايت", "Satellite") : nm);
                            postUi(() -> { toast(s("أُضيف جهاز ستلايت", "Satellite device added")); devicesLoaded = false; loadDevices(); });
                        } catch (Exception e) {
                            postUi(() -> { if (handleSessionExpired(e)) return; toast(s("تعذّر إضافة الجهاز", "Could not add the device")); });
                        }
                    });
                })
                .show();
    }

    private void loadDevices() {
        if (loadingDevices) return;
        loadingDevices = true;
        devicesError = "";
        io.execute(() -> {
            try {
                final List<MangoClient.Device> list = MangoClient.fetchDevices(token);
                postUi(() -> {
                    loadingDevices = false;
                    devices = list;
                    devicesLoaded = true;
                    devicesError = "";
                    render();
                });
            } catch (Exception e) {
                postUi(() -> {
                    loadingDevices = false;
                    if (handleSessionExpired(e)) return;
                    devicesError = s("تعذّر تحميل الأجهزة. تحقق من الاتصال ثم أعد المحاولة", "Could not load devices. Check your connection and try again");
                    render();
                });
            }
        });
    }

    // ---------------------------------------------------------------- device + audios

    private void showDevice() {
        final MangoClient.Device d = currentDevice;
        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = pill(s("رجوع", "Back"), cText());
        back.setOnClickListener(v -> {
            currentDevice = null;
        resetScrollNext = true;
            channelsLoaded = false;
            channelsError = "";
            audios = new ArrayList<>();
            render();
        });
        top.addView(back);
        content.addView(top, new LinearLayout.LayoutParams(-1, -2));

        header(s("مانجو", "Mango"), s("الجهاز: ", "Device: ") + deviceName(d) + s(" — أضف الصوتيات من ملف M3U", " — Add audios from an M3U file"));

        LinearLayout pickCard = card();
        TextView pc = tv(s("صوتيات من ملف M3U على جهازك", "Audios from an M3U file on your phone"), cText(), 17, true);
        pc.setGravity(Gravity.CENTER);
        pickCard.addView(pc);
        TextView pn = tv(pendingEntries.isEmpty()
                ? s("ما فيه ملف محدد بعد", "No file picked yet")
                : s("جاهز للرفع: ", "Ready to upload: ") + pendingEntries.size(), cDim(), 12.5f, false);
        pn.setGravity(Gravity.CENTER);
        pn.setPadding(0, dp(4), 0, 0);
        pickCard.addView(pn);
        content.addView(pickCard, blockLp(0));

        TextView pickBtn = primaryButton(s("اختر ملف M3U من الجهاز", "Pick an M3U file from the device"), 18f, 60);
        pickBtn.setOnClickListener(v -> pickM3u());
        content.addView(pickBtn, blockLp(12));

        TextView addBtn = primaryButton(s("إضافة الصوتيات دفعة واحدة", "Add all audios at once"), 18f, 60);
        addBtn.setOnClickListener(v -> confirmSync());
        content.addView(addBtn, blockLp(10));

        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        String title = channelsLoaded ? s("الصوتيات على الجهاز (", "Audios on the device (") + audios.size() + ")" : s("الصوتيات على الجهاز", "Audios on the device");
        TextView ht = tv(title, cText(), 15.5f, true);
        header.addView(ht, new LinearLayout.LayoutParams(0, -2, 1));
        TextView multi = pill(multiSelect ? s("إنهاء", "Done") : s("تحديد", "Select"), cText());
        multi.setOnClickListener(v -> { multiSelect = !multiSelect; selectedIds.clear(); render(); });
        header.addView(multi);
        TextView refresh = pill(s("تحديث", "Refresh"), cText());
        refresh.setOnClickListener(v -> loadAudios());
        header.addView(refresh);
        content.addView(header, blockLp(18));
        if (multiSelect && !audios.isEmpty()) {
            LinearLayout mbar = new LinearLayout(a);
            mbar.setOrientation(LinearLayout.HORIZONTAL);
            TextView allBtn = pill(selectedIds.size() == audios.size() ? s("إلغاء الكل", "Clear all") : s("تحديد الكل", "Select all"), cText());
            allBtn.setOnClickListener(v -> {
                if (selectedIds.size() == audios.size()) selectedIds.clear();
                else for (MangoClient.AudioItem it : audios) if (it.id != null) selectedIds.add(it.id);
                render();
            });
            mbar.addView(allBtn, new LinearLayout.LayoutParams(0, -2, 1));
            TextView delSel = pill(s("حذف المحدد (", "Delete selected (") + selectedIds.size() + ")", RED);
            delSel.setOnClickListener(v -> confirmDeleteSelected());
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(0, -2, 1);
            dl.setMargins(dp(8), 0, 0, 0);
            mbar.addView(delSel, dl);
            content.addView(mbar, blockLp(8));
        }

        if (loadingAudios && !channelsLoaded) {
            content.addView(loadingPanel(s("جارٍ تحميل صوتيات الجهاز…", "Loading device audios…")), blockLp(12));
            return;
        }
        if (!channelsError.isEmpty()) {
            LinearLayout p = card();
            TextView msg = tv(channelsError, RED, 13.5f, false);
            msg.setGravity(Gravity.CENTER);
            p.addView(msg);
            TextView retry = primaryButton(s("إعادة المحاولة", "Try again"), 15f, 46);
            retry.setOnClickListener(v -> loadAudios());
            p.addView(retry, blockLp(12));
            content.addView(p, blockLp(12));
            return;
        }
        if (channelsLoaded && audios.isEmpty()) {
            LinearLayout p = card();
            TextView msg = tv(s("لا توجد صوتيات على هذا الجهاز بعد", "No audios on this device yet"), cDim(), 13.5f, false);
            msg.setGravity(Gravity.CENTER);
            p.addView(msg);
            content.addView(p, blockLp(12));
            return;
        }
        for (int idx = 0; idx < audios.size(); idx++) {
            final int pos = idx;
            final MangoClient.AudioItem item = audios.get(idx);
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(borderBox(cLine(), cCard(), 1, 16));
            row.setPadding(dp(14), dp(10), dp(8), dp(10));
            TextView name = tv(item.name, cText(), 14.5f, true);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            if (multiSelect) {
                final boolean picked = item.id != null && selectedIds.contains(item.id);
                TextView mark = pill(picked ? s("✓ محدد", "✓ Selected") : s("تحديد", "Select"), picked ? RED : cText());
                mark.setOnClickListener(v -> {
                    if (item.id == null) return;
                    if (!selectedIds.add(item.id)) selectedIds.remove(item.id);
                    render();
                });
                row.addView(mark);
                row.setOnClickListener(v -> {
                    if (item.id == null) return;
                    if (!selectedIds.add(item.id)) selectedIds.remove(item.id);
                    render();
                });
            } else {
                TextView up = pill("▲", cText());
                up.setEnabled(pos > 0);
                up.setAlpha(pos > 0 ? 1f : 0.35f);
                up.setOnClickListener(v -> moveAudio(pos, -1));
                row.addView(up);
                TextView down = pill("▼", cText());
                down.setEnabled(pos < audios.size() - 1);
                down.setAlpha(pos < audios.size() - 1 ? 1f : 0.35f);
                down.setOnClickListener(v -> moveAudio(pos, 1));
                row.addView(down);
                TextView edit = pill("✏️", cText());
                edit.setOnClickListener(v -> showEditAudioDialog(item));
                row.addView(edit);
                TextView del = pill(s("حذف", "Delete"), RED);
                del.setOnClickListener(v -> confirmDeleteAudio(item));
                row.addView(del);
            }
            content.addView(row, blockLp(8));
        }
    }

    private LinearLayout loadingPanel(String text) {
        LinearLayout p = card();
        ProgressBar pb = new ProgressBar(a);
        pb.setIndeterminate(true);
        p.addView(pb, new LinearLayout.LayoutParams(dp(30), dp(30)));
        TextView msg = tv(text, cDim(), 13, false);
        msg.setGravity(Gravity.CENTER);
        msg.setPadding(0, dp(8), 0, 0);
        p.addView(msg);
        return p;
    }

    private void moveAudio(final int pos, final int dir) {
        if (currentDevice == null || token == null || token.isEmpty()) return;
        final int target = pos + dir;
        if (pos < 0 || target < 0 || target >= audios.size()) return;
        final MangoClient.AudioItem a = audios.get(pos);
        final MangoClient.AudioItem b = audios.get(target);
        if (a.id == null || a.id.isEmpty() || b.id == null || b.id.isEmpty()) return;
        final String sn = currentDevice.stbId;
        final String sa = a.showNo == null || a.showNo.isEmpty() ? String.valueOf(pos + 1) : a.showNo;
        final String sb = b.showNo == null || b.showNo.isEmpty() ? String.valueOf(target + 1) : b.showNo;
        io.execute(() -> {
            try {
                MangoClient.sortAudio(token, a.id, sb, b.id, sa);
                postUi(() -> {
                    try {
                        if (target < audios.size() && pos < audios.size()) java.util.Collections.swap(audios, pos, target);
                        render();
                        loadAudios();
                    } catch (Throwable t) { }
                });
            } catch (Exception e) {
                postUi(() -> {
                    if (handleSessionExpired(e)) return;
                    toast(s("تعذّر حفظ الترتيب", "Could not save the order"));
                });
            }
        });
    }
    private void loadAudios() {
        if (currentDevice == null || loadingAudios) return;
        loadingAudios = true;
        channelsError = "";
        final String sn = currentDevice.stbId;
        io.execute(() -> {
            try {
                final List<MangoClient.AudioItem> list = MangoClient.fetchAudioList(token, sn);
                postUi(() -> {
                    loadingAudios = false;
                    audios = list;
                    channelsLoaded = true;
                    channelsError = "";
                    render();
                });
            } catch (Exception e) {
                postUi(() -> {
                    loadingAudios = false;
                    if (handleSessionExpired(e)) return;
                    channelsError = s("تعذّر تحميل صوتيات الجهاز. تحقق من الاتصال ثم أعد المحاولة", "Could not load the device audios. Check your connection and try again");
                    render();
                });
            }
        });
    }

    private void confirmDeleteSelected() {
        if (currentDevice == null || selectedIds.isEmpty()) return;
        final int n = selectedIds.size();
        new AlertDialog.Builder(a)
                .setTitle(s("حذف الصوتيات المحددة", "Delete selected audios"))
                .setMessage(s("هل تريد حذف " + n + " صوتية من هذا الجهاز؟", "Delete " + n + (n == 1 ? " audio" : " audios") + " from this device?"))
                .setNegativeButton(s("إلغاء", "Cancel"), null)
                .setPositiveButton(s("حذف", "Delete"), (d, w) -> deleteSelected())
                .show();
    }

    private void deleteSelected() {
        if (currentDevice == null || selectedIds.isEmpty()) return;
        final String sn = currentDevice.stbId;
        final List<String> ids = new ArrayList<>(selectedIds);
        io.execute(() -> {
            try {
                MangoClient.deleteAudio(token, ids, sn);
                postUi(() -> {
                    toast(s("حُذفت الصوتيات المحددة", "Selected audios deleted"));
                    selectedIds.clear();
                    multiSelect = false;
                    loadAudios();
                });
            } catch (Exception e) {
                postUi(() -> {
                    if (handleSessionExpired(e)) return;
                    toast(s("تعذّر حذف الصوتيات", "Could not delete the audios"));
                });
            }
        });
    }

    private void showEditAudioDialog(final MangoClient.AudioItem item) {
        if (item == null || item.id == null || item.id.isEmpty() || currentDevice == null || token == null || token.isEmpty()) return;
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(12), dp(12), dp(12));
        box.setBackground(borderBox(ACCENT, cCard(), 2, 20));
        TextView title = tv(s("تعديل الصوتية", "Edit audio"), cText(), 16f, true);
        box.addView(title);
        final EditText nameBox = field(box, s("اسم الصوتية", "Audio name"), InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_NEXT);
        nameBox.setText(item.name);
        final EditText urlBox = field(box, s("الرابط", "URL"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, EditorInfo.IME_ACTION_DONE);
        urlBox.setText(item.url);
        LinearLayout btns = new LinearLayout(a);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER_VERTICAL);
        TextView cancel = pill(s("إلغاء", "Cancel"), cText());
        TextView save = primaryButton(s("حفظ", "Save"), 14f, 44);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1f);
        clp.setMargins(dp(2), dp(12), dp(4), 0);
        btns.addView(cancel, clp);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        slp.setMargins(dp(4), dp(12), dp(2), 0);
        btns.addView(save, slp);
        box.addView(btns, blockLp(0));
        final AlertDialog dlg = new AlertDialog.Builder(a).setView(box).create();
        dlg.show();
        try {
            android.view.Window dw = dlg.getWindow();
            if (dw != null) {
                dw.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
                android.view.WindowManager.LayoutParams wlp = dw.getAttributes();
                wlp.width = (int) (a.getResources().getDisplayMetrics().widthPixels * 0.96f);
                dw.setAttributes(wlp);
            }
        } catch (Throwable ignored) { }
        cancel.setOnClickListener(v -> { try { dlg.dismiss(); } catch (Throwable ignored) { } });
        save.setOnClickListener(v -> {
            final String nm = nameBox.getText().toString().trim();
            final String ur = urlBox.getText().toString().trim();
            if (nm.isEmpty() || ur.isEmpty()) { toast(s("أدخل الاسم والرابط", "Enter name and URL")); return; }
            save.setEnabled(false);
            final String sn = currentDevice.stbId;
            io.execute(() -> {
                try {
                    MangoClient.editAudio(token, item.id, sn, nm, ur);
                    postUi(() -> {
                        try { dlg.dismiss(); } catch (Throwable ignored) { }
                        toast(s("حُفظت التعديلات", "Changes saved"));
                        loadAudios();
                    });
                } catch (Exception e) {
                    postUi(() -> {
                        save.setEnabled(true);
                        if (handleSessionExpired(e)) return;
                        toast(s("تعذّر حفظ التعديلات", "Could not save changes"));
                    });
                }
            });
        });
    }

    private void confirmDeleteAudio(final MangoClient.AudioItem item) {
        new AlertDialog.Builder(a)
                .setTitle(s("حذف الصوتية", "Delete audio"))
                .setMessage(s("هل تريد حذف «" + item.name + "» من هذا الجهاز؟", "Delete \"" + item.name + "\" from this device?"))
                .setNegativeButton(s("إلغاء", "Cancel"), null)
                .setPositiveButton(s("حذف", "Delete"), (d, w) -> deleteAudio(item))
                .show();
    }

    private void deleteAudio(final MangoClient.AudioItem item) {
        if (currentDevice == null) return;
        final String sn = currentDevice.stbId;
        List<String> ids = new ArrayList<>();
        ids.add(item.id);
        io.execute(() -> {
            try {
                MangoClient.deleteAudio(token, ids, sn);
                postUi(() -> {
                    toast(s("حُذفت الصوتية", "Audio deleted"));
                    loadAudios();
                });
            } catch (Exception e) {
                postUi(() -> {
                    if (handleSessionExpired(e)) return;
                    toast(s("تعذّر حذف الصوتية", "Could not delete the audio"));
                });
            }
        });
    }

    // ---------------------------------------------------------------- add the playlist

    private String baseKey(String url) {
        if (url == null) return "";
        String s = url.trim();
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        while (s.endsWith("#") || s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s.toLowerCase();
    }

    private static final int ADD = 0, UPDATE = 1, SKIP = 2;

    private static final class Plan {
        final int action;
        final String name, url;
        final MangoClient.AudioItem existing;
        Plan(int action, String name, String url, MangoClient.AudioItem existing) {
            this.action = action; this.name = name; this.url = url; this.existing = existing;
        }
    }

    private List<Plan> buildPlan(LinksExport.Content content, YamanAccess.Grant fox, AnisAccess.Grant anis, int proc) {
        List<Plan> plan = new ArrayList<>();
        List<String[]> entries = new ArrayList<>(pendingEntries);
        boolean[] used = new boolean[audios.size()];
        for (String[] en : entries) {
            String name = en[0];
            String url = Urls.http(en[1]);
            String base = baseKey(url);
            int match = -1;
            for (int j = 0; j < audios.size(); j++) {
                if (used[j]) continue;
                MangoClient.AudioItem it = audios.get(j);
                if (!base.isEmpty() && baseKey(it.url).equals(base)) { match = j; break; }
                if (it.name != null && it.name.trim().equalsIgnoreCase(name)) { match = j; break; }
            }
            if (match >= 0) {
                used[match] = true;
                MangoClient.AudioItem it = audios.get(match);
                String oldUrl = it.url == null ? "" : it.url.trim();
                if (oldUrl.endsWith("#")) oldUrl = oldUrl.substring(0, oldUrl.length() - 1);
                boolean same = oldUrl.equals(url) && it.name != null && it.name.trim().equalsIgnoreCase(name);
                plan.add(new Plan(same ? SKIP : UPDATE, name, url, it));
            } else {
                plan.add(new Plan(ADD, name, url, null));
            }
        }
        return plan;
    }

    private void confirmSync() {
        if (token == null || token.isEmpty() || currentDevice == null) return;
        final LinksExport.Content content = LinksExport.Content.FOX;
        if (pendingEntries.isEmpty()) {
            toast(s("ما فيه روابط للإضافة — اختر ملف M3U أو أرسل قائمة من تبويب روابط", "No links to add — pick an M3U file or send a list from the Links tab"));
            return;
        }
        final MangoClient.Device dev = currentDevice;
        final List<Plan> plan;
        try {
            plan = buildPlan(content, null, null, 0);
        } catch (RuntimeException e) {
            toast(s("تعذّر تجهيز قائمة الصوتيات", "Could not prepare the audio list"));
            return;
        }
        int adds = 0, updates = 0, skips = 0;
        for (Plan p : plan) {
            if (p.action == ADD) adds++;
            else if (p.action == UPDATE) updates++;
            else skips++;
        }
        String what = s("صوتيات الملف", "File audios");
        String msg = s("ستُضاف " + what + " (" + plan.size() + ") إلى الجهاز «" + deviceName(dev)
                + "» باستخدام توكناتك المحفوظة. إن كانت الصوتيات موجودة فستُحدَّث روابطها."
                + "\n\nللإضافة: " + adds + " · للتحديث: " + updates + " · بلا تغيير: " + skips,
                "Will add " + what + " (" + plan.size() + ") to \"" + deviceName(dev)
                + "\" using your saved tokens. Audios that already exist will have their links updated."
                + "\n\nAdd: " + adds + " · Update: " + updates + " · Unchanged: " + skips);
        new AlertDialog.Builder(a)
                .setTitle(s("إضافة الصوتيات", "Add audios"))
                .setMessage(msg)
                .setNegativeButton(s("إلغاء", "Cancel"), null)
                .setPositiveButton(s("إضافة", "Add"), (d, w) -> startSync(plan, dev))
                .show();
    }

    private void needTokenDialog(String title, String message) {
        new AlertDialog.Builder(a)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton(s("رجوع", "Back"), null)
                .setPositiveButton(s("فتح الإعدادات", "Open Settings"), (d, w) -> {
                    if (a instanceof MainActivity) ((MainActivity) a).openSettingsTab();
                })
                .show();
    }

    private void showWorkDialog(String first) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(14), dp(22), dp(6));
        ProgressBar pb = new ProgressBar(a);
        pb.setIndeterminate(true);
        box.addView(pb, new LinearLayout.LayoutParams(dp(32), dp(32)));
        workText = tv(first, cText(), 14, false);
        workText.setPadding(0, dp(10), 0, 0);
        box.addView(workText);
        workStop = false;
        workDialog = new AlertDialog.Builder(a)
                .setTitle(s("إضافة الصوتيات", "Add audios"))
                .setView(box)
                .setNegativeButton(s("إيقاف", "Stop"), (d, w) -> workStop = true)
                .setCancelable(false)
                .create();
        workDialog.show();
    }

    private void startSync(final List<Plan> plan, final MangoClient.Device dev) {
        final String sn = dev.stbId;
        final String iot = dev.iotId;
        showWorkDialog(s("جارٍ تجهيز قائمة الصوتيات…", "Preparing the audio list…"));
        io.execute(() -> {
            // The MetaMango receiver lists newly added audios in reverse of the order they are
            // sent, so send the batch backwards once here (same as 1.45) to keep Yaman FM order.
            final List<Plan> queue = new ArrayList<>(plan);
            Collections.reverse(queue);
            // 1.5.23: reversed batch shows FR…Live per brand on the receiver, but FoX goes first
            // and Anis second — keep Fox before Anis after the reversal.
            List<Plan> foxFirst = new ArrayList<>(), anisLast = new ArrayList<>();
            for (Plan p : queue) {
                if (p.name != null && p.name.startsWith("Anis")) anisLast.add(p); else foxFirst.add(p);
            }
            // 1.5.28: the receiver lists newest first, so push Anis first and FoX last —
            // the resulting device list starts with FoX (FR…Live) then Anis (FR…Live).
            queue.clear();
            queue.addAll(anisLast);
            queue.addAll(foxFirst);
            int added = 0, updated = 0, skipped = 0, failed = 0;
            int index = 0;
            for (final Plan p : queue) {
                if (workStop || Thread.currentThread().isInterrupted()) break;
                index++;
                final int n = index, total = queue.size();
                if (p.action == SKIP) {
                    skipped++;
                    postUi(() -> { if (workText != null) workText.setText(s("جارٍ المعالجة " + n + " من " + total + "…", "Processing " + n + " of " + total + "…")); });
                    continue;
                }
                final String actionText = p.action == ADD
                        ? s("جارٍ إضافة الصوتيات… " + n + " من " + total, "Adding audios… " + n + " of " + total)
                        : s("جارٍ تحديث روابط الصوتيات…", "Updating audio links…");
                postUi(() -> { if (workText != null) workText.setText(actionText); });
                try {
                    if (p.action == UPDATE && p.existing != null) {
                        MangoClient.editAudio(token, p.existing.id, sn, p.name, p.url);
                        updated++;
                    } else {
                        MangoClient.addAudio(token, sn, iot, p.name, p.url);
                        added++;
                    }
                } catch (Exception e) {
                    if (isAuthFailure(e)) {
                        postUi(() -> {
                            if (workDialog != null && workDialog.isShowing()) workDialog.dismiss();
                            handleSessionExpired(e);
                        });
                        return;
                    }
                    failed++;
                }
                try { Thread.sleep(350); } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            final int fAdded = added, fUpdated = updated, fSkipped = skipped, fFailed = failed;
            final boolean stopped = workStop;
            postUi(() -> {
                if (workDialog != null && workDialog.isShowing()) workDialog.dismiss();
                String res = s("أُضيفت " + fAdded + " صوتية، وحُدّثت " + fUpdated + "، وتم تخطّي " + fSkipped
                        + "، وتعذّرت " + fFailed + ".",
                    "Added " + fAdded + ", updated " + fUpdated + ", skipped " + fSkipped + ", failed " + fFailed + ".");
                if (stopped) res += s("\nتم إيقاف العملية قبل اكتمالها. يمكنك إعادة المحاولة لإكمال الباقي.", "\nStopped before finishing. You can try again to complete the rest.");
                new AlertDialog.Builder(a)
                        .setTitle(s("النتيجة", "Result"))
                        .setMessage(res)
                        .setPositiveButton(s("تم", "OK"), (d, w) -> loadAudios())
                        .show();
            });
        });
    }

    // ---------------------------------------------------------------- errors / session

    private boolean isAuthFailure(Exception e) {
        if (!(e instanceof MangoClient.ApiException)) return false;
        MangoClient.ApiException ae = (MangoClient.ApiException) e;
        String m = ae.getMessage() == null ? "" : ae.getMessage();
        return m.contains("Token rejected") || m.contains("HTTP 401") || m.contains("session has expired")
                || "401".equals(ae.code) || "U1001".equals(ae.code) || "B0001".equals(ae.code);
    }

    private boolean handleSessionExpired(Exception e) {
        if (!isAuthFailure(e)) return false;
        token = "";
        prefs().edit().remove("mango_token").apply();
        devices = new ArrayList<>();
        devicesLoaded = false;
        currentDevice = null;
        resetScrollNext = true;
        audios = new ArrayList<>();
        channelsLoaded = false;
        loadingDevices = false;
        loadingAudios = false;
        loginErrorText = s("انتهت جلسة مانجو. سجّل الدخول مرة أخرى.", "Your Mango session has ended. Sign in again.");
        render();
        return true;
    }

    private String codeOf(Exception e) {
        if (e instanceof MangoClient.ApiException) {
            String c = ((MangoClient.ApiException) e).code;
            if (c != null && !c.isEmpty()) return c;
        }
        String m = e.getMessage() == null ? "" : e.getMessage();
        for (String c : new String[]{"B0005", "B0006", "U1003", "U6008", "I1101", "I1102", "I1103",
                "I1104", "I1105", "I1106", "I1301", "I1302", "I1306"}) {
            if (m.contains(c)) return c;
        }
        return "";
    }

    private String describeLogin(Exception e, boolean phone) {
        String code = codeOf(e);
        if ("B0005".equals(code)) return s("هذا الحساب معطّل. تواصل مع إدارة مانجو", "This account is disabled. Contact Mango support");
        if ("U1003".equals(code) || "U6008".equals(code)) return s("هذا الحساب مسجّل الدخول على جهاز آخر", "This account is signed in on another device");
        if ("I1301".equals(code)) return phone ? s("لا يوجد حساب بهذا الرقم", "No account with this number") : s("لا يوجد حساب بهذا البريد الإلكتروني", "No account with this email");
        if ("I1302".equals(code)) return s("كلمة المرور غير صحيحة", "Incorrect password");
        if ("I1306".equals(code) || "I1106".equals(code)) return s("الحساب يحتاج تحققًا إضافيًا من موقع مانجو. سجّل الدخول من الموقع ثم أعد المحاولة", "This account needs extra verification on the Mango website. Sign in there, then try again");
        if ("I1101".equals(code) || "B0006".equals(code)) return s("رمز التحقق غير صحيح. حدّث الصورة وأدخل الرمز الجديد", "Incorrect verification code. Refresh the image and enter the new code");
        if ("I1102".equals(code)) return s("انتهت صلاحية رمز التحقق. حدّث الصورة وأدخل الرمز الجديد", "The verification code expired. Refresh the image and enter the new code");
        if ("I1103".equals(code)) return s("طُلبت رموز تحقق كثيرة. انتظر قليلاً ثم أعد المحاولة", "Too many codes requested. Wait a moment and try again");
        if ("I1104".equals(code)) return s("بلغت الحد اليومي لرموز التحقق. حاول مرة أخرى غدًا", "Daily code limit reached. Try again tomorrow");
        if ("I1105".equals(code)) return s("صورة التحقق غير جاهزة. حدّث الصورة ثم أعد المحاولة", "The verification image is not ready. Refresh it and try again");
        String m = e.getMessage() == null ? "" : e.getMessage();
        if (m.contains("Token rejected")) return s("انتهت جلسة مانجو. سجّل الدخول مرة أخرى", "Your Mango session has ended. Sign in again");
        if (m.toLowerCase().contains("timeout") || m.toLowerCase().contains("network")
                || m.toLowerCase().contains("unable") || m.toLowerCase().contains("failed to connect")) {
            return s("تعذّر الاتصال بخدمة مانجو. تحقق من اتصالك بالإنترنت ثم أعد المحاولة", "Could not reach Mango. Check your internet connection and try again");
        }
        if (!m.isEmpty() && !m.startsWith("code ")) return m;
        return s("تعذّر تسجيل الدخول. تحقق من البيانات ثم أعد المحاولة", "Sign-in failed. Check your details and try again");
    }
}
