# AI_CONTEXT: ComicCatalog (Android APK, v1.1)

## 1. Среда и правила общения
- Устройство: Android 9 (Dirty Unicorns, Root, Termux), без Gradle.
- Общение: дружеский тон («бро»), код выдавать максимально компактно (без лишних отступов или через Python-скрипты), разбивать на короткие блоки, чтобы не обрезалось буфером чата и Termux.
- Фильтр чата: не вставлять прямые длинные ссылки (резать через переменные) и не писать длинные простыни за один раз.
- GitHub: репозиторий b0HDJ0PH0/ComicCatalog (ветка main). Перед началом работы в новом чате пользователь прикрепит AI_CONTEXT.md и project_code.txt через скрепку (+).

## 2. Архитектура проекта (v1.1)
- AndroidManifest.xml: пакет com.comic.catalog, minSdk 21, targetSdk 28, android:largeHeap="true", android:icon="@mipmap/ic_launcher", Theme.Black.NoTitleBar.
- MainActivity.java: WebView + JS-мост "Android".
  * Мульти-пути с чекбоксами (paths_json).
  * Обычное сканирование (startScanAsync) работает в фоне со счетчиком прогресса, индексирует папки с XML (ComicInfo.xml / comickinfo_custom.xml), а папки с >= 2 картинками без XML добавляет в общий список с пустыми тегами (без создания XML на диске). Папки с 1 картинкой (cover.*) пропускаются.
  * Кнопки +XML (overwriteCustomXmlForDir) и -XML (deleteCustomXmlForDir) работают рекурсивно только по custom XML и не запускают переиндексацию до нажатия «Сохранить».
  * Сортировка альбомов на главном экране: по дате папки (dir.lastModified()) и по алфавиту.

## 3. Нативная галерея и дизайн
- GalleryActivity.java: чистый Android UI на 60 FPS без WebView (GridView на 3 колонки -> ListView-портянка в стиле Mihon).
  * LruCache в RAM + фоновый пул из 3 потоков (RGB_565).
  * ZoomLayout: зум двумя пальцами (1.0x–3.5x), панорамирование одним пальцем при зуме, сброс двойным тапом.
- Дизайн (assets/index.html): AMOLED #000000, выпуклые плитки с закруглением 2px, иконка из 1375106.png, бесшовный фон assets/bkg.webp (уменьшен в 2 раза).

## 4. Команда сборки в Termux
cd ~/ComicApp && rm -rf build/obj build/apk build/unsigned.apk build/res.zip && mkdir -p build/obj build/apk && aapt2 compile --dir res -o build/res.zip && aapt2 link -o build/unsigned.apk --manifest AndroidManifest.xml -I /system/framework/framework-res.apk -A assets build/res.zip --java build/gen && javac --release 8 -classpath lib/android.jar -d build/obj src/com/comic/catalog/*.java && d8 --lib lib/android.jar --output build/apk build/obj/com/comic/catalog/*.class && cd build/apk && zip -u ../unsigned.apk classes.dex && cd ~/ComicApp && apksigner sign --ks build/debug.keystore --ks-pass pass:android --out /storage/emulated/0/Download/ComicCatalog.apk build/unsigned.apk

## 5. План на следующий сеанс (v1.2)
1. Починить баг с отображением/позиционированием фона bkg.webp (в index.html и GalleryActivity.java).
2. Дальнейшие улучшения по запросу пользователя.
