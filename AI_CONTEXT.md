# AI_CONTEXT: ComicCatalog (Android APK)

## 1. Цель проекта и текущий статус
- **Цель:** Нативное Android-приложение для локального каталога ~1000 папок с комиксами. Сканирует папки на наличие `ComicInfo.xml` / `comickinfo.xml`, парсит теги из `<Genre>тег1, тег2...</Genre>` и строит быструю визуальную галерею.
- **Архитектура:** Гибрид `WebView` + нативный Java-мост (`@JavascriptInterface` с именем `"Android"`).
  - `AndroidManifest.xml`: пакет `com.comic.catalog`, `minSdkVersion="21"`, `targetSdkVersion="28"`, тема `@android:style/Theme.Black.NoTitleBar`.
  - `src/com/comic/catalog/MainActivity.java`: нативный сканер папок, XML-парсер (`XmlPullParser`), генератор кэша миниатюр (`getCacheDir()/thumbs2`, `160x240px`, JPEG 70%), JSON-кэш (`getFilesDir()/cache.json`), запуск внешних читалок/галерей и копирование путей в буфер обмена (`ClipboardManager` + `Vibrator`).
  - `assets/index.html`: темный UI (`#000000`), поиск по тегам, сортировка тегов (по популярности / А-Я), выбор колонок (`3`–`7` в ряд), сетка плиток (`gap: 1px`) с порционной подгрузкой при скролле (Infinite Scroll) и анимациями нажатия/копирования.
- **Текущий этап:** Собрана версия v1.1 с черной темой (убрана белая вспышка при запуске), генератором легких миниатюр `160x240px` в `thumbs2` и порционным рендером. На стадии тестирования этой сборки (проверка плавности скролла на 7 колонках и корректного открытия папки/картинки в платной версии CDisplayEx — пакет `com.progdigy.cdisplay`).
- **Жёсткие требования пользователя к UI/UX:**
  1. **Строго тёмная тема (`#000000`)** везде, никаких белых вспышек при старте.
  2. Верхний блок поиска и выбора тегов идеален — не ломать его структуру и дизайн.
  3. Короткий тап по плитке — открытие комикса во внешней программе (`com.progdigy.cdisplay` или системный выбор галерей). Долгий тап (450 мс) — анимация, виброотклик и копирование полного пути к папке в буфер обмена.
  4. Поддержка вложенных папок: если в папке с XML нет картинок, брать `cover.*` из родительской папки-обертки.

## 2. Среда разработки и правила генерации кода
- **Устройство:** Android 9 (кастом Dirty Unicorns), есть Root (`su`), Termux.
- **Сборка APK (без Gradle):**
  - Ресурсы и манифест: `aapt2 link -o build/unsigned.apk --manifest AndroidManifest.xml -I /system/framework/framework-res.apk -A assets --java build/gen`
  - Компиляция Java: `javac --release 8 -classpath lib/android.jar -d build/obj src/com/comic/catalog/MainActivity.java` (в `lib/android.jar` лежит урезанный `android-24.jar` из пакета `ecj` на 3.2 МБ, а компилятор в Termux современный OpenJDK — используем `--release 8` и классические анонимные классы без лямбд, API 26+ при необходимости вызывать через Reflection).
  - Упаковка DEX и подпись: `d8 --lib lib/android.jar --output build/apk build/obj/com/comic/catalog/*.class`, `cd build/apk && zip -u ../unsigned.apk classes.dex`, `apksigner sign --ks build/debug.keystore --ks-pass pass:android --out /storage/emulated/0/Download/ComicCatalog.apk build/unsigned.apk`.
- **Формат выдачи кода в чате:** Максимально компактный, без лишних отступов и воды. Большие файлы разбивать на части (`cat << 'EOF' > ...` и `cat << 'EOF' >> ...`), так как длинные блоки обрезаются интерфейсом чата.

## 3. Решённые баги и костыли (не наступать снова)
1. **Фильтр URL в чате:** Любые длинные `https://...` ссылки в ответах обрезаются до домена. Никогда не давать прямые длинные URL одной строкой — разбивать на bash-переменные или брать файлы локально.
2. **Атрибуты в `AndroidManifest.xml`:** При передаче `xmlns:android` следить, чтобы не обрезался путь `/apk/res/android`, а `aapt2` обязательно давать `-I /system/framework/framework-res.apk` (в урезанном `lib/android.jar` из `ecj` нет таблицы атрибутов `resources.arsc`, из-за чего падает `attribute android:... not found`).
3. **`prompt()` в WebView не работает:** Не использовать JS `prompt()` без `WebChromeClient` — настройки пути реализованы через кастомное HTML-модальное окно `#pathModal`.
4. **Белая вспышка при запуске:** Лечится только комбинацией `android:theme="@android:style/Theme.Black.NoTitleBar"` в манифесте + `webView.setBackgroundColor(0xFF000000);` в Java.
5. **ОOM и чёрные квадраты при скролле:** Грузить оригиналы фото в `WebView` нельзя — обязательно сжимать в `getCacheDir()/thumbs2` через `BitmapFactory.Options.inSampleSize` + рендерить DOM порциями (`appendBatch`).
6. **`FileUriExposedException` на Android 9:** Отключается в `onCreate` через Reflection вызов `StrictMode.disableDeathOnFileUriExposure()`.
7. **CDisplayEx (`com.progdigy.cdisplay`):** Не видит одиночные `file://...jpg` в общем списке `image/*`. Пробуем передавать папку как `application/x-cbz` напрямую в пакет `com.progdigy.cdisplay`, с фоллбэком на `Intent.createChooser` для `image/*`.

## 4. Работа с GitHub (аккаунт b0HDJ0PH0)
- **Репозиторий:** `https://github.com` (ветка `main`).
- **Авторизация и пуш:** Токен GitHub хранится в системе (достается через `su` при необходимости, либо закэширован в `gh` / `git credential`). Безопасный пуш без интерактивного ввода делается через `printf`:
  `printf "https://b0HDJ0PH0:%s@github.com\n" "$TOKEN" | git credential approve && git push -u origin main` (или напрямую через `git push`, если `gh auth` активен).
