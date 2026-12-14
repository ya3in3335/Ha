#!/usr/bin/env python3
"""Glass fork: remove "YouTube Music" branding from the UI strings.

Run from glass-music/ after every upstream pull:

    python3 scripts/glass_debrand.py

It is idempotent. On a merge conflict in a strings.xml, take upstream's side for that
file and run this script again instead of resolving the conflict by hand.

* en (values/), ar and fr get hand-written neutral wording per key. ar and fr gain the
  key when upstream has no translation, so Arabic and French users never fall back to
  the English brand text.
* Every other locale gets a plain replacement of the brand with the app name.
"""

import pathlib
import re
import sys
from xml.sax.saxutils import escape

ROOT = pathlib.Path(__file__).resolve().parent.parent / "shared/src/commonMain/composeResources"
APP_NAME = "Glass Music"
BRAND = re.compile(r"YouTube\s*Music|YT\s*Music|يوتيوب\s*ميوزك", re.IGNORECASE)

# key: (en, ar, fr)
OVERRIDES = {
    "playlist_cover_local_description": (
        "Change the cover on this device without changing your online playlist.",
        "غيّر الغلاف على هذا الجهاز دون تغيير قائمة التشغيل على الإنترنت.",
        "Changer la couverture sur cet appareil sans modifier la playlist en ligne.",
    ),
    "playlist_cover_youtube": ("Sync with your account", "مزامنة مع حسابك", "Synchroniser avec votre compte"),
    "edit_playlist_cover_note": (
        "Syncing a playlist cover requires a Google account verified with a phone number.",
        "لمزامنة غلاف قائمة التشغيل يلزم حساب Google مؤكَّد برقم هاتف.",
        "La synchronisation de la couverture nécessite un compte Google vérifié par numéro de téléphone.",
    ),
    "youtube_canvas_quality_desc": (
        "Resolution for music videos used as canvas backgrounds",
        "دقة فيديوهات الموسيقى المعروضة كخلفية (Canvas)",
        "Résolution des clips utilisés comme arrière-plans Canvas",
    ),
    "clearing_search_history_progress": (
        "Clearing search history… %1$d submitted for removal",
        "جارٍ مسح سجل البحث… أُرسل %1$d للحذف",
        "Effacement de l’historique… %1$d envoyés pour suppression",
    ),
    "discord_button1_text_default": ("Listen to this song", "استمع إلى هذه الأغنية", "Écouter ce titre"),
    "block_ai_slop_artists_desc": (
        "Check visible songs and hide those labeled as AI-generated. Also hide artists on Override92/AiSList. The CC BY-NC 4.0 list updates daily and works offline.",
        "يفحص الأغاني الظاهرة ويخفي الموسومة بأنها مولّدة بالذكاء الاصطناعي، ويخفي فناني قائمة Override92/AiSList. القائمة (CC BY-NC 4.0) تتحدّث يوميًا وتعمل دون اتصال.",
        "Vérifie les titres visibles et masque ceux marqués comme générés par IA. Masque aussi les artistes de la liste Override92/AiSList. La liste CC BY-NC 4.0 est mise à jour chaque jour et fonctionne hors ligne.",
    ),
    "export_format_m3u_description": ("Playlist file with online song links", "ملف قائمة تشغيل بروابط الأغاني", "Fichier de playlist avec liens des titres"),
    "sign_in_to_youtube_music": ("Sign in to your account", "سجّل الدخول إلى حسابك", "Connectez-vous à votre compte"),
    "start_typing_to_search_music": ("Start typing to search music", "ابدأ الكتابة للبحث عن الموسيقى", "Commencez à taper pour chercher de la musique"),
    "uploaded_song_to_youtube_music": ("Uploaded song to your account", "رُفعت الأغنية إلى حسابك", "Titre envoyé sur votre compte"),
    "youtube_music": (APP_NAME, None, None),
    "song_share_link_description": (
        "song.link opens a page with the song on other music services. Links with a timestamp and podcast episodes always use the direct link.",
        "song.link يفتح صفحة فيها الأغنية على خدمات موسيقى أخرى. الروابط ذات التوقيت وحلقات البودكاست تستعمل دائمًا الرابط المباشر.",
        "song.link ouvre une page avec le titre sur d’autres services. Les liens horodatés et les épisodes de podcast utilisent toujours le lien direct.",
    ),
    "refetch_desc": ("Fetch the latest metadata online", "جلب أحدث البيانات من الإنترنت", "Récupérer les dernières métadonnées en ligne"),
    "account_logout_message": (
        "You will be signed out of your account on this device. Downloaded and local content will remain available.",
        "سيُسجَّل خروجك من حسابك على هذا الجهاز. يبقى المحتوى المنزَّل والمحلي متاحًا.",
        "Vous serez déconnecté de votre compte sur cet appareil. Le contenu téléchargé et local restera disponible.",
    ),
    "spotify_import_destination_description": (
        "Create a synced playlist or add these songs to one you can edit.",
        "أنشئ قائمة تشغيل متزامنة أو أضف هذه الأغاني إلى قائمة يمكنك تعديلها.",
        "Créez une playlist synchronisée ou ajoutez ces titres à une playlist modifiable.",
    ),
    "spotify_import_create_new_playlist": ("Create a new synced playlist", "إنشاء قائمة تشغيل متزامنة جديدة", "Créer une nouvelle playlist synchronisée"),
    "menu_show_in_youtube_music": ("Open in browser", "افتح في المتصفح", "Ouvrir dans le navigateur"),
    "dislike_this_song_on_youtube_music": ("Dislike this song", "لا تعجبني هذه الأغنية", "Je n’aime pas ce titre"),
    "uploaded_songs_subtitle": ("Songs you’ve uploaded to your account", "الأغاني التي رفعتها إلى حسابك", "Titres envoyés sur votre compte"),
    "uploaded_songs_empty_hint": (
        "Songs you upload to your account will appear here.",
        "ستظهر هنا الأغاني التي ترفعها إلى حسابك.",
        "Les titres que vous envoyez sur votre compte apparaîtront ici.",
    ),
    "sign_in_youtube_music": ("Sign in to your account", "سجّل الدخول إلى حسابك", "Connectez-vous à votre compte"),
    "channel_switch_browse_hint": (
        "Open the profile picture menu on the web page and choose your channel, then select %1$s.",
        "افتح قائمة صورة الملف الشخصي في صفحة الويب واختر قناتك، ثم اختر %1$s.",
        "Ouvrez le menu de la photo de profil sur la page web et choisissez votre chaîne, puis sélectionnez %1$s.",
    ),
    "playback_error_explicit_sign_in": (
        "Sign in to your account to play this explicit track.",
        "سجّل الدخول إلى حسابك لتشغيل هذا المقطع الصريح.",
        "Connectez-vous à votre compte pour lire ce titre explicite.",
    ),
    "import_provider_youtube": ("Online playlists", None, None),
    "import_provider_youtube_desc": (
        "Import public playlists from their links",
        "استورد قوائم التشغيل العامة من روابطها",
        "Importer des playlists publiques depuis leurs liens",
    ),
    "import_paste_youtube_link": ("Paste playlist link", "الصق رابط قائمة التشغيل", "Coller le lien de la playlist"),
    "import_source_youtube_music": ("Online playlists", "قوائم تشغيل على الإنترنت", "Playlists en ligne"),
    "canvas_source_youtube_music_video": ("Music video", "فيديو موسيقي", "Clip vidéo"),
    "upload_sign_in_required": (
        "Sign in to your account before uploading songs.",
        "سجّل الدخول إلى حسابك قبل رفع الأغاني.",
        "Connectez-vous à votre compte avant d’envoyer des titres.",
    ),
    "upload_unsupported_type": (
        "This file format is not supported. Convert it to MP3, M4A, WMA, FLAC, or OGG before uploading. Ogg Opus files (.opus) are also supported.",
        "صيغة هذا الملف غير مدعومة. حوّله إلى MP3 أو M4A أو WMA أو FLAC أو OGG قبل الرفع. ملفات Ogg Opus ‏(.opus) مدعومة أيضًا.",
        "Ce format n’est pas pris en charge. Convertissez-le en MP3, M4A, WMA, FLAC ou OGG avant l’envoi. Les fichiers Ogg Opus (.opus) sont aussi pris en charge.",
    ),
    "upload_too_large": ("Uploads must be smaller than 300 MB.", "يجب أن يكون حجم الملف المرفوع أقل من 300 م.ب.", "Les envois doivent faire moins de 300 Mo."),
    "upload_already_exists": (
        "This song is already in your uploads.",
        "هذه الأغنية موجودة بالفعل في ملفاتك المرفوعة.",
        "Ce titre est déjà dans vos envois.",
    ),
    "delete_upload_question": ("Delete this upload from your account?", "هل تريد حذف هذا الملف المرفوع من حسابك؟", "Supprimer cet envoi de votre compte ?"),
    "youtube_request_failed": ("Could not load content. Try again.", "تعذّر تحميل المحتوى. حاول مجددًا.", "Impossible de charger le contenu. Réessayez."),
    "youtube_request_failed_http": (
        "The server could not complete the request (HTTP %1$d). Try again later.",
        "تعذّر على الخادم إتمام الطلب (HTTP %1$d). حاول لاحقًا.",
        "Le serveur n’a pas pu traiter la demande (HTTP %1$d). Réessayez plus tard.",
    ),
    "album_save_to_account": ("Save to your account", "احفظ في حسابك", "Enregistrer dans votre compte"),
    "album_saved_to_account": ("Album saved to the selected account.", "حُفظ الألبوم في الحساب المحدد.", "Album enregistré dans le compte sélectionné."),
    "playlist_removed_from_youtube": (
        "This playlist is no longer available online and was removed from your library. Downloaded songs are still available.",
        "لم تعد قائمة التشغيل هذه متاحة على الإنترنت فحُذفت من مكتبتك. تبقى الأغاني المنزَّلة متاحة.",
        "Cette playlist n’est plus disponible en ligne et a été retirée de votre bibliothèque. Les titres téléchargés restent disponibles.",
    ),
    "settings_content_language_summary": ("Language used for search and recommendations", "لغة البحث والتوصيات", "Langue de la recherche et des recommandations"),
    "settings_content_country_summary": ("Region used for charts and recommendations", "المنطقة المستعملة للأغاني الرائجة والتوصيات", "Région des classements et des recommandations"),
    "youtube_sync_failed": (
        "Could not sync with your account. Check your connection or sign in again.",
        "تعذّرت المزامنة مع حسابك. تحقّق من الاتصال أو سجّل الدخول مجددًا.",
        "Impossible de synchroniser avec votre compte. Vérifiez la connexion ou reconnectez-vous.",
    ),
}

LOCALE_COLUMN = {"values": 0, "values-ar": 1, "values-fr": 2}
STRING = re.compile(r'(<string name="([^"]+)"([^>]*)>)(.*?)(</string>)', re.DOTALL)


def android_escape(text: str) -> str:
    return escape(text).replace("'", "\\'").replace('"', '\\"')


def process(directory: pathlib.Path) -> int:
    path = directory / "strings.xml"
    if not path.exists():
        return 0
    original = path.read_text(encoding="utf-8")
    column = LOCALE_COLUMN.get(directory.name)
    seen = set()

    def replace(match: re.Match) -> str:
        opening, key, _, body, closing = match.groups()
        seen.add(key)
        if column is not None and key in OVERRIDES and OVERRIDES[key][column] is not None:
            return opening + android_escape(OVERRIDES[key][column]) + closing
        return opening + BRAND.sub(APP_NAME, body) + closing

    text = STRING.sub(replace, original)

    if column in (1, 2):
        missing = [
            k for k, v in OVERRIDES.items() if v[column] is not None and k not in seen and f'name="{k}"' in (ROOT / "values/strings.xml").read_text(encoding="utf-8")
        ]
        if missing:
            block = "".join(f'    <string name="{k}">{android_escape(OVERRIDES[k][column])}</string>\n' for k in missing)
            end = text.rindex("</resources>")
            text = text[:end] + "    <!-- Glass fork: neutral wording, see scripts/glass_debrand.py -->\n" + block + text[end:]

    # Plurals and string arrays: brand replacement only.
    text = re.sub(r"(<item[^>]*>)(.*?)(</item>)", lambda m: m.group(1) + BRAND.sub(APP_NAME, m.group(2)) + m.group(3), text, flags=re.DOTALL)

    if text != original:
        path.write_text(text, encoding="utf-8")
        return 1
    return 0


def main() -> int:
    changed = sum(process(d) for d in sorted(ROOT.glob("values*")) if d.is_dir())
    left = [
        (d.name, len(BRAND.findall(re.sub(r"<!--.*?-->", "", (d / "strings.xml").read_text(encoding="utf-8"), flags=re.DOTALL))))
        for d in sorted(ROOT.glob("values*"))
        if (d / "strings.xml").exists()
    ]
    remaining = [x for x in left if x[1]]
    print(f"updated {changed} files; brand mentions left outside comments: {remaining or 'none'}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
