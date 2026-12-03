# Light Log Schema v1

Light Log включён по умолчанию и хранится только локально. Передача по сети не выполняется. Экспорт создаётся пользователем вручную в формате `events.jsonl.gz`.

`events.jsonl` — это **JSON Lines (JSONL)**: каждая физическая строка файла является самостоятельным JSON-объектом. Файл не является одним JSON-объектом или массивом, поэтому его нужно открывать в режиме JSON Lines / NDJSON, а не проверять обычным JSON-валидатором.

`schema_version` всегда равен `1`. Поля этой версии не переименовываются и не меняют смысл; несовместимые дополнения получают новую версию схемы.

Событие `search_impression` может дополнительно содержать `query_embedding_cache_hit`
(`true` / `false`, либо `null`, если эмбеддинг не запрашивался) и
`latency_ms.query_embedding_cache_lookup` (время обращения к кэшу в миллисекундах,
либо `null`). При попадании в кэш `latency_ms.model.text_encoder` равен `null`:
модель для этого запроса не запускалась.

Дополнительное поле `latency_ms.model_package_load` содержит время вызова загрузки
активного пакета в миллисекундах, включая чтение и проверку его файлов. Оно входит
в `latency_ms.total`, но не в `latency_ms.model.text_encoder`. В записях, созданных
до добавления этой метрики, поле отсутствует. `total` не включает задержку ввода
перед запуском поиска и формирование диагностических данных после его измерения.

## Диагностика логирования

Экспортный заголовок содержит `logging_health`, чтобы отличать пропуски данных модели от сбоев сохранения самих логов:

```json lines
{
  "logging_health": {
    "events_created": 128,
    "events_persisted": 126,
    "events_dropped": 2,
    "events_pruned": 0,
    "last_success_at_ms": 1764000000000,
    "last_error_type": "SQLiteFullException",
    "last_error_at_ms": 1764000000100
  }
}
```

Поля `last_success_at_ms`, `last_error_type` и `last_error_at_ms` необязательны: пока соответствующего события не было, текущая реализация не включает их в JSON-объект.

При ошибке записи текущая реализация обновляет `logging_health`, если это возможно, и дублирует техническое сообщение в Logcat. Отдельное событие `logging_error` не записывается: попытка записать его в уже недоступное хранилище не была бы надёжной.

Light Log и его диагностика автономны: им не нужны Android Studio, ADB, сеть или внешний сервис. События хранятся в локальной БД, а `logging_health` — в отдельном минимальном атомарном файле во внутреннем хранилище приложения. После каждой попытки записи этот файл обновляет счётчики и последнюю ошибку.

Хранилище Light Log кольцевое: сохраняются последние 10 000 событий, более старые записи удаляются. Число таких удалений накапливается в `events_pruned`.

Событие самого сбоя может не сохраниться при заполненном диске, аварийном завершении процесса или повреждённой БД. В этих случаях экспорт всё равно читает последнее доступное `logging_health` из отдельного файла и показывает расхождение `events_created` / `events_persisted`. Logcat может дублировать сообщения для разработки, но не считается источником данных и не нужен для экспорта.

## Заголовок экспорта

Первая строка — `export_header`:

```json lines
{
  "schema_version": 1,
  "record_type": "export_header",
  "exported_at_ms": 1764000000000,
  "app_version": "1.0",
  "device_info": {
    "manufacturer": "Google",
    "model": "Pixel 8",
    "device": "shiba",
    "android_release": "16",
    "android_sdk": 36,
    "supported_abis": ["arm64-v8a"],
    "cpu_cores": 8,
    "total_ram_mb": 7800,
    "memory_class_mb": 384,
    "available_storage_mb": 42000,
    "execution_provider": "CPU"
  },
  "model": {
    "release_tag": "v0.2.0-mobile",
    "onnx_sha256": "…"
  }
}
```

## Показ выдачи

`search_impression` записывается один раз после debounce и завершения поиска. Промежуточные символы при наборе не логируются. В `candidates` сохраняется не более 20 элементов: сначала показанные пользователю результаты в порядке выдачи, затем ближайшие к прохождению порога отклонённые кандидаты.

```json lines
{
  "schema_version": 1,
  "record_type": "search_impression",
  "search_id": "uuid-v4",
  "session_id": "uuid-v4",
  "timestamp_ms": 1764000000000,
  "query_text": "ахахаха",
  "expanded_query": "ахахаха смех хахаха hahaha",
  "query_expansion_version": "laughter-v2",
  "model_release_tag": "v0.2.0-mobile",
  "relevance_filter": {
    "corpus_size": 318,
    "raw_cosine_gte": 0.25,
    "raw_bm25_gte": 3.4838
  },
  "latency_ms": {
    "database_search": 4,
    "model": {
      "text_encoder": 18,
      "visual_text_encoder": null,
      "reranker": 0
    },
    "scoring": {
      "dense": 2,
      "bm25": 1,
      "fusion": 1
    },
    "total": 26
  },
  "candidates": [
    {
      "diagnostic_order": 1,
      "rank": 1,
      "displayed": true,
      "file_hash": "sha256…",
      "file_name": "cat.jpg",
      "mime_type": "image/jpeg",
      "candidate_input": {
        "description": "грустный кот в капюшоне",
        "tags": ["кот", "грусть"],
        "extracted_text_chunks": [
          {
            "source": "ocr",
            "timestamp_ms": null,
            "text": "I should buy a boat",
            "model_release_tag": "v0.3.6-mobile"
          }
        ],
        "indexed_text": "грустный кот в капюшоне\nкот грусть"
      },
      "scores": {
        "text_raw": 0.71,
        "bm25_raw": 4.2,
        "text_normalized": 0.91,
        "bm25_normalized": 1.0,
        "final": 0.95
      },
      "relevance": {
        "corpus_size": 318,
        "raw_cosine_gte": 0.25,
        "raw_bm25_gte": 3.4838,
        "exact_tag_match": false,
        "passed_by_dense": true,
        "passed_by_bm25": true,
        "passed_by_exact_tag": false,
        "passed_relevance_filter": true
      }
    }
  ]
}
```

`null` в задержке модели означает, что компонент в этом поиске не использовался. `0` означает, что компонент был использован, но измеренная задержка меньше 1 мс. До нормализации кандидат остаётся в выдаче, если он прошёл хотя бы одно условие: точное совпадение тега, совпадение по префиксу, с одной ошибкой в слове, с изменением пробелов или по похожим буквам в OCR, буквальное совпадение символьного запроса, `raw_cosine >= 0.25` или `raw_bm25 >= tb(N)`, где `N` — `corpus_size` проиндексированных документов:

```kotlin
val tb = minOf(
    3.5f,
    0.65f * ln((maxOf(corpusSize, 3) - 0.5f) / 1.5f + 1.0f)
)
```

Для символьных запросов dense-канал и кэш эмбеддингов не используются, их значения в диагностике равны `null`. Поля `passed_by_prefix`, `passed_by_symbol`, `passed_by_fuzzy`, `passed_by_spacing` и `passed_by_mixed_script_ocr` показывают дополнительные причины попадания в выдачу. Префиксный поиск требует совпадения всех токенов длиной от двух символов, причём хотя бы один должен быть префиксом длиной не менее трёх символов. Нечёткое совпадение допускает одну вставку, удаление или замену символа в каждом слове запроса длиной от четырёх символов; остальные значимые слова должны совпасть точно, по префиксу или с одной ошибкой. Сопоставление пробелов допускает объединение или разделение до трёх соседних слов с точным совпадением букв и минимумом пяти символов в объединённом слове; оно не объединяет слова через пунктуацию или перенос строки. Для кириллического запроса допускается сопоставление похожих латинских и кириллических символов в OCR-блоке со смешанными алфавитами; исходный текст не изменяется. Символьный запрос ищется как буквальная подстрока; для одиночных запросов со скобками `()`, `[]`, `{}` и `<>` открывающая и закрывающая скобки одной пары считаются совпадением. Многосимвольные выражения, включая смайлики, остаются буквальными.

В `relevance` каждой записи фиксируются фактически использованные пороги и все причины прохождения; это сохраняет контекст при будущих динамических правилах. `exact_tag_match` срабатывает при совпадении полного нормализованного запроса с тегом либо при наличии однословного тега среди токенов запроса. У отклонённого диагностического кандидата `rank`, `text_normalized`, `bm25_normalized` и `final` равны `null`, а `displayed` — `false`; его raw-скоры и причины отказа позволяют калибровать пороги. Если в базе нет ни одного проиндексированного документа, `candidates` — пустой массив. Версия `laughter-v2` удаляет пробелы по краям и приводит запрос к нижнему регистру независимо от локали, затем распознаёт повторяющиеся `ха` / `аха` / `ha` и добавляет отсутствующие термины `смех`, `хахаха`, `hahaha`; мини-словарь сленга не применяется. В старых записях может встречаться `laughter-v1`.

## Действие по выдаче

```json lines
{
  "schema_version": 1,
  "record_type": "search_action",
  "search_id": "uuid-v4",
  "session_id": "uuid-v4",
  "timestamp_ms": 1764000001450,
  "action_type": "open",
  "file_hash": "sha256…",
  "rank": 2,
  "time_since_impression_ms": 1450
}
```

Контракт допускает `open`, `copy`, `share`, `favorite`, `reformulate`, `abandon`. Приложение записывает `open`, `copy`, `share`, `favorite`, `reformulate` и `abandon`; отправка фиксируется после успешного открытия системного окна выбора приложения.

Если пользователь открыл результат и затем перешёл свайпом к другому кандидату той же выдачи, действие `copy`, `share` или `favorite` записывается с фактическим `rank` этого кандидата. Просмотр из поиска не включает мемы вне списка кандидатов текущего `search_id`.

## Индексация

Для каждой попытки обработки одного мема записывается `indexing_event`, включая ошибку OCR/ASR до запуска текстового индексатора. В `model_latency_ms` фиксируется время каждого реально вызванного компонента: `text_encoder`, `visual_encoder`, `ocr_engine`, `asr_engine`, `reranker`. Дополнительно сохраняются `database_write_ms` и `total_ms`.

Для фоновой обработки `total_ms` измеряет время от начала обработки файла до завершения текстовой индексации, включая OCR, ASR и открытие моделей, но без ожидания в очереди. Ручная переиндексация только текстовых эмбеддингов фиксируется отдельно, и её `total_ms` относится к текстовому этапу. При отмене задачи событие не гарантируется. Старые события не пересчитываются.

Поля `ocr.detector_ms` и `ocr.recognizer_ms` содержат суммарное время вызовов соответствующих ONNX-моделей для всех кадров файла; `ocr.model_open_ms` — загрузку OCR-моделей, `ocr.total_ms` — весь этап OCR, включая подготовку изображений и запись текста. `stats.ocr_frames` и `stats.ocr_text_blocks` показывают количество кадров и уникальных текстовых блоков, `stats.ocr_recognizer_cache_hits` — сколько раз распознавание пропущено из-за точного совпадения области с предыдущим кадром. В `asr.model_open_ms` и `text_encoder.model_open_ms` записывается время открытия моделей. `error_stage` указывает этап сбоя. При отсутствии или пропуске этапа его метрики равны `null`.

Для YOLO в `ocr` также записываются `detector_confidence_threshold`, максимальная корректная оценка до порога `detector_max_raw_score`, количество оценок не ниже порога `detector_above_threshold`, число прошедших проверку координат `detector_valid_boxes`, количество после подавления пересечений `detector_boxes_after_nms` и максимальная оставшаяся оценка `detector_max_score_after_nms`. Количества суммируются по кадрам, максимумы относятся ко всему файлу; оценка может принадлежать любому месту кадра, а не искомому символу. Если детектор не запускался, поля равны `null`. Координаты, изображение и распознанный текст эти метрики не содержат.

Для ASR событие содержит три согласованных набора данных:

- `step_latency_ms.extract_media`, `step_latency_ms.asr`, `step_latency_ms.text_encode` — время декодирования аудио, инференса ASR и построения текстового эмбеддинга;
- `stats.asr_audio_chunks`, `stats.asr_text_chunks`, `stats.asr_characters` — объём обработанных данных;
- `asr` — расширенная диагностика: доступность runtime, наличие дорожки, отдельные задержки, количество чанков и символов.

Если этап не запускался, его время и статистика записываются как `null`, а не как ноль. Для видео без аудиодорожки `asr.runtime_available=true`, `asr.audio_track_found=false`, количество чанков равно `0`.

```json lines
{
  "schema_version": 1,
  "record_type": "indexing_event",
  "file_hash": "sha256…",
  "model_release_tag": "v0.3.8-mobile",
  "media_type": "video",
  "stats": {
    "asr_audio_chunks": 3,
    "asr_text_chunks": 3,
    "asr_characters": 54,
    "ocr_frames": null,
    "ocr_text_blocks": null,
    "ocr_recognizer_cache_hits": null
  },
  "step_latency_ms": {
    "extract_media": 182,
    "asr": 846,
    "text_encode": 31,
    "ocr": null
  },
  "model_latency_ms": {
    "text_encoder": 31,
    "visual_encoder": null,
    "ocr_engine": null,
    "asr_engine": 846,
    "reranker": null
  },
  "ocr": {
    "detector_architecture": "yolo11n-text",
    "model_open_ms": null,
    "detector_ms": null,
    "recognizer_ms": null,
    "total_ms": null
  },
  "text_encoder": {
    "model_open_ms": 55
  },
  "asr": {
    "runtime_available": true,
    "audio_track_found": true,
    "audio_decode_ms": 182,
    "model_open_ms": 240,
    "inference_ms": 846,
    "audio_chunk_count": 3,
    "text_chunk_count": 3,
    "text_character_count": 54,
    "total_ms": 1094
  },
  "database_write_ms": 4,
  "total_ms": 1400,
  "status": "done",
  "error_stage": null,
  "error_type": null
}
```

## Импорт и ручная разметка

Целевой контракт предусматривает один `import_batch` на пачку добавления и `import_item` на каждый выбранный файл. Эти события пока не записываются приложением; до их реализации импорт не следует считать источником размеченного датасета.

```json lines
{
  "schema_version": 1,
  "record_type": "import_item",
  "session_id": "uuid-v4",
  "batch_id": "uuid-v4",
  "timestamp_ms": 1764000000000,
  "source": "gallery",
  "file_hash": "sha256…",
  "file_name": "cat.jpg",
  "mime_type": "image/jpeg",
  "result": "imported",
  "latency_ms": 84
}
```
Допустимые `source`: `gallery`, `files`, `share`. Допустимые `result`: `imported`, `duplicate`, `unsupported`, `source_unavailable`, `storage_error`.

Импорт сам по себе не создаёт размеченный датасет. Пользовательская разметка фиксируется отдельным `meme_annotation` при каждом успешном сохранении описания или тегов:

```json lines
{
  "schema_version": 1,
  "record_type": "meme_annotation",
  "session_id": "uuid-v4",
  "timestamp_ms": 1764000001200,
  "file_hash": "sha256…",
  "description": "грустный кот в капюшоне",
  "tags": ["кот", "грусть"],
  "annotation_source": "user"
}
```

После реализации `import_item` связка `media/<file_hash>`, `import_item` и последнего `meme_annotation` будет давать данные для формирования датасета. Исходные URI, абсолютные пути и имена каталогов не записываются.

## Full Debug Bundle

Полный архив создаётся только по явному действию пользователя. Копии медиа включены в экспорт по умолчанию, но пользователь может отключить их перед созданием архива. Full Debug Bundle содержит `events.jsonl`, `technical_events.jsonl`, `memes.jsonl`, `ocr_text.jsonl` и `media/<file_hash>`. Каждая строка `ocr_text.jsonl` — текущий сохранённый OCR-блок: `file_hash`, `source`, `timestamp_ms`, `text`, `model_release_tag`, `created_at_ms`. Это снимок на момент экспорта, а не история обработки; для файлов без OCR-блоков строк нет. ASR-текст в этот файл не включается. При экспорте без копий медиа создаётся только обычный журнал, без `ocr_text.jsonl`. Снимок `candidate_input` в событии выдачи остаётся источником данных на момент поиска, даже если пользователь позднее изменил описание, теги или извлечённый OCR/ASR-текст.

В Debug-сборке пользователь также может вручную очистить локальные записи. Очищаются Light Log, health-метрики и технический журнал, включая устаревший файл старого формата на устройстве; уже выгруженные архивы, медиафайлы и пакет модели не изменяются.
