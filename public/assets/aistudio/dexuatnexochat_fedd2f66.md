# Đề xuất biến tấu giao diện NexoChat — tươi trẻ, sáng, dễ thương, nhiều chủ đề

> Hướng làm: **giữ nguyên nền tảng UI hiện có** (bố cục, component, điều hướng, Material 3 Expressive, 12 palette, canvas, glass) và **biến tấu** bằng token, vài chỉnh sửa component, thêm gói chủ đề. Không đụng `data/`, `agent/`, ViewModel, route, string. Mọi chức năng giữ nguyên.

---

## 1. Nền tảng có sẵn tận dụng được

- Màu đi qua `MaterialTheme.colorScheme` (~1.268 chỗ), chỉ 10 file hardcode màu → đổi token là cả app đổi.
- Đã có: 12 `ThemePalette`, `CustomThemePalette`, ảnh nền `HarnessCanvas`, `ThemeMode` (Sáng/Tối/AMOLED), Material You, Glass/Liquid Glass.
- Đã có nét dễ thương: icon `Rounded`, progress `SQUIGGLY`, `MaterialShapes` (Cookie/Sunny/Clover) ở `ChatEmptyState`, `SpinningCookie`, `SlidingSegmentedControl`.
- Đã dùng `Expressive*` (Buttons, List, Menu, Controls) → chỉ cần chỉnh một chỗ.

## 2. Những chỗ khiến đang "cổ điển" (chỉnh là đổi cảm giác)

- `Shape.kt`: bo 6/8/12/16/24dp, comment "flat, professional".
- `Theme.kt`: `MotionScheme.standard()` ("calm instead of playful").
- Seed mặc định xanh Google (`ThemePalette.BLUE`).
- Composer bo 14dp + viền 1dp; thẻ phụ trong `Bubbles.kt` bo 10dp + viền 1dp; chip model ở `MainHeader.kt` bo 8–10dp.
- 433 chỗ `RoundedCornerShape(...)` viết thẳng.

---

## 3. Biến tấu theo 4 lớp (từ rẻ đến tốn công)

### Lớp A — Token (cả app đổi ngay, gần như không đụng logic)
- `Shape.kt`: `xs 10 · s 14 · m 20 · l 28 · xl 36dp`.
- `Theme.kt`: chuyển sang `MotionScheme.expressive()` cho pack dễ thương (giữ `standard` cho pack "Điềm tĩnh").
- `Type.kt`: đổi sang font tròn có đủ dấu tiếng Việt (ứng viên Nunito / Quicksand / Be Vietnam Pro, kiểm tra glyph trước khi bundle); `HarnessMono` giữ nguyên.
- Bề mặt: ưu tiên `surfaceContainer*` pastel, nền kem ấm thay xám lạnh.

### Lớp B — Gói chủ đề (nhiều chủ đề để chọn)
Mở rộng `ThemePalette` + `CustomThemePalette` thành **ThemePack** = màu + thang bo + font + kiểu nền + motion. Không tạo hệ thống song song:
```kotlin
data class NexoThemePack(
    val id: String, val name: String,
    val seed: Color, val secondary: Color?, val tertiary: Color?,
    val canvas: CanvasStyle,   // phẳng / gradient / chấm bi / ảnh
    val shapeScale: Float,     // nhân thang bo (1.0 = chuẩn mới)
    val motion: MotionPreset,  // BOUNCY / CALM
)
```
- Sinh `ColorScheme` bằng `materialkolor` như `PersonalColors.kt` hiện tại.
- Dữ liệu `ThemePalette` đã lưu tự quy đổi sang pack tương ứng (không mất cài đặt).
- Giữ `ThemeMode`, Material You ("Theo hình nền"), ảnh nền canvas ("Của tôi").

| Chủ đề | Seed gợi ý | Cảm giác |
|---|---|---|
| Kẹo Đào (mặc định) | `#FF8FB1` | hồng đào + kem |
| Bạc Hà | `#5FD3B5` | xanh bạc hà |
| Nắng Mai | `#FFC857` | vàng bơ |
| Oải Hương | `#B39DFF` | tím pastel |
| Mây Trời | `#7CC4FF` | xanh da trời |
| Matcha | `#9CCB7A` | xanh lá sữa |
| Cam Đào | `#FF9E7A` | hoàng hôn nhẹ |
| Trà Sữa | `#C9A27E` | nâu be kem |
| Dâu Sữa | `#FF7A9C` | hồng đậm |
| Đêm Sao | `#8E7CFF` | bản tối dễ thương |
| Theo hình nền | dynamic | Material You |
| Của tôi | tuỳ chọn | màu + ảnh nền riêng |

Màn chọn: nâng cấp `ThemeColorSection.kt` thành lưới thẻ có xem trước live (mini khung chat mẫu).

### Lớp C — Chỉnh component hiện có (giữ bố cục, đổi chất liệu)
| Chỗ | File | Biến tấu |
|---|---|---|
| Bubble người dùng | `Bubbles.kt:85` | bo 22dp, đuôi nhỏ, tint `primaryContainer` |
| Thẻ phụ | `Bubbles.kt:149-151` | bỏ viền 1dp, bo 16dp, nền tint nhẹ |
| Composer | `MessageComposer.kt` | bo 28dp, bỏ viền khi chưa focus, focus phát sáng nhẹ; nút gửi nảy khi bấm |
| Header | `MainHeader.kt` | chip model thành pill, nút tròn mềm |
| Màn hình trống | `ChatEmptyState.kt` | giữ lưới starter + Cookie shapes, thêm lời chào theo giờ, màu theo pack |
| Thẻ tool / thinking | `ToolCallCard.kt`, `ThinkingBlock.kt`, `InlineActivity.kt` | bỏ viền, tint pastel, bo lớn |
| Sheet / dialog | `HarnessGlassSheets.kt`, `HarnessGlassDialogs.kt` | góc trên 28–36dp |
| Nút, list, menu, switch | `common/Expressive*.kt`, `HarnessGlassSwitch.kt` | pill, tile bo lớn |
| Sidebar | `SidebarExpressive.kt` | mục dạng tile bo lớn, footer pill |
| Settings | `SettingsExpressive.kt` (`SettingsPanel`, `SettingRow`) | nhóm bo lớn, icon trong ô màu; chỉ sửa lớp bọc, các section giữ nguyên |
| Code / terminal | `files/`, `terminal/`, `CodeTokenColors` | giữ mono + tương phản; chỉ bo khung, thanh phím pill; token màu có bản sáng/tối theo pack |

### Lớp D — Điểm nhấn tuỳ chọn (làm sau, có thể tắt)
- Mascot/sticker nhỏ ở màn trống, loading, lỗi nhẹ nhàng.
- Nền gradient/chấm bi nhẹ phía sau chat.
- Hiệu ứng pop khi có tin nhắn mới, confetti nhỏ khi hoàn tất tác vụ.

---

## 4. Lộ trình (cuốn chiếu, build luôn chạy được)

1. **Lớp A + mockup 3 chủ đề** — nhỏ. `ui/theme/` (~13 file). Xem thử là biết hợp gu không.
2. **Lớp B** — vừa. ThemePack + migrate + màn chọn chủ đề.
3. **Lớp C** — gom các `RoundedCornerShape` inline về `MaterialTheme.shapes`, rồi chỉnh component theo bảng. Ưu tiên chat (Bubbles, Composer, Header, EmptyState).
4. **Lớp D** — tuỳ chọn.

An toàn:
- Cờ `uiStyle = CLASSIC | SOFT` để bật dần theo màn, lỗi thì quay lại.
- `git diff --stat` mỗi PR không được có `data/`, `agent/`, ViewModel.
- Giữ `stringResource`, `testTag`, `contentDescription`.
- Chụp ảnh từng pack × sáng/tối để so trước/sau (có `ChatListTestActivity` bản debug).

## 5. Rủi ro

- 433 `RoundedCornerShape` inline: không gom thì đổi theme mà góc không đổi.
- `dynamicColor` hiện thắng palette: cần quy tắc rõ (pack chọn tay thắng, chỉ "Theo hình nền" dùng dynamic).
- Pastel dễ thiếu tương phản: kiểm tra WCAG AA cho chữ, code, diff, terminal.
- Hiệu năng máy tầm trung: pack mặc định không dùng blur; animation nảy có tuỳ chọn giảm.
- `ArtifactThemeState`, `RichRenderView`, `ResponseChart` lấy màu từ theme: test lại với pack mới.
- Thư mục `AndroidHarness-4.1-release/` trong zip là bản sao source cũ: không sửa.

## 6. Cần bạn chốt

- Pack mặc định: Kẹo Đào hay Bạc Hà?
- Font: Nunito / Quicksand / Be Vietnam Pro?
- Có làm Lớp D (mascot, nền họa tiết) không?
- Giữ Glass dạng tuỳ chọn hay bỏ cho gọn?

---

## 7. Bổ sung: theme gradient + viền lấp lánh

**Làm được, và đã có nền sẵn:** `chat/components/ShimmerOutline.kt` (69 dòng) có `Modifier.shimmerOutline(...)` vẽ một vệt sáng chạy quanh viền bằng `sweepGradient`. Hiện mới dùng ở `FloatingSubagentDeck`. Nó chạy ở draw-phase nên animate không làm recompose. Chỉ cần nâng thành hệ thống dùng chung theo theme.

### 7.1. Mở rộng ThemePack
```kotlin
data class GradientSpec(
    val colors: List<Color>,         // 2-4 màu
    val angle: Float = 135f,         // linear
    val kind: GradientKind = LINEAR  // LINEAR | RADIAL | SWEEP | MESH
)
data class SparkleSpec(
    val borderGradient: GradientSpec?,   // viền chuyển màu
    val glowColor: Color?,               // vệt sáng chạy quanh viền
    val glowArcs: Int = 1,               // số vệt (tái dùng arcs của shimmerOutline)
    val particles: ParticleStyle = NONE, // NONE | STARS | DOTS | HEARTS
    val level: SparkleLevel = SUBTLE     // OFF | SUBTLE | FULL
)
```
`NexoThemePack` thêm 2 trường: `gradient: GradientSpec?` và `sparkle: SparkleSpec?`. Pack cũ để `null` = y như bản phẳng.

### 7.2. Dùng ở đâu (có chọn lọc, tránh rối mắt)
| Chỗ | Hiệu ứng |
|---|---|
| Nền chat / màn hình trống | gradient mềm 2-3 màu pastel (mở rộng `HarnessCanvas` thêm chế độ gradient, không cần ảnh) |
| Bubble người dùng | nền gradient theo pack, không viền |
| Composer | viền gradient; khi focus hoặc AI đang trả lời thì có vệt sáng chạy quanh (`shimmerOutline`) |
| Nút gửi | gradient + lấp lánh nhẹ khi bấm |
| Chip model, thẻ starter | viền gradient mảnh 1-1.5dp |
| Thẻ tool đang chạy | vệt sáng chạy quanh viền, xong thì tắt (đã có cơ chế `intensity`) |
| Sheet / dialog | viền gradient mảnh ở mép trên |
| Hạt lấp lánh (sao, tim) | chỉ ở màn trống, header, nút gửi; lớp `Canvas` riêng, số hạt giới hạn |

Không áp gradient/lấp lánh lên: vùng đọc dài (thân câu trả lời), code, diff, terminal, bảng. Giữ nền phẳng để dễ đọc.

### 7.3. Gợi ý bộ theme gradient
| Theme | Gradient | Viền lấp lánh |
|---|---|---|
| Kẹo Bông | hồng → tím nhạt | vệt trắng-hồng |
| Cực Quang | bạc hà → xanh lam → tím | vệt xanh ngọc |
| Hoàng Hôn | cam đào → hồng → tím | vệt vàng kem |
| Đại Dương | xanh ngọc → xanh navy | vệt trắng xanh |
| Kẹo Cầu Vồng | hồng → vàng → xanh bạc hà | vệt đa sắc (sweep) |
| Thiên Hà | tím đậm → xanh đêm → hồng (bản tối) | sao nhỏ + vệt tím |
| Nắng Mật Ong | vàng bơ → cam nhạt | vệt vàng ánh kim |
| Anh Đào | hồng nhạt → trắng | cánh hoa/tim nhỏ rơi nhẹ ở màn trống |
| Neon Dễ Thương | hồng → xanh cyan (bản tối) | viền phát sáng rõ |

Mỗi theme có sẵn cả bản sáng và tối khi có thể; AMOLED giữ gradient chỉ ở viền/nhấn, nền đen thật.

### 7.4. Cài đặt cho người dùng
- Thêm mục "Hiệu ứng lấp lánh": **Tắt / Nhẹ / Đầy đủ** (lưu trong `SettingsRepository`, cạnh `glassEnabled`, `motionBlur`).
- Tự giảm về **Nhẹ/Tắt** khi bật tiết kiệm pin, hoặc khi hệ thống tắt animation (`ANIMATOR_DURATION_SCALE = 0`).
- Có thể chọn riêng: gradient nền / viền / hạt.

### 7.5. Lưu ý kỹ thuật
- Vệt sáng viền: tái dùng `shimmerOutline`; chỉ chạy khi cần (focus, đang stream, tool đang chạy), dùng một `InfiniteTransition` chung thay vì mỗi thẻ một cái.
- `sweepGradient` ở `shimmerOutline` tạo 41 điểm màu mỗi frame; với nhiều thẻ cùng lúc cần cache brush hoặc giới hạn số thẻ đang animate.
- Hạt lấp lánh: vẽ bằng một `Canvas`, tối đa ~20-30 hạt, tạm dừng khi cuộn nhanh hoặc app ở nền.
- Gradient trên `Surface` trong suốt: kiểm tra chung với `HarnessGlass` (glass đang đặt `background/surface = Transparent`), nên khi bật gradient thì mặc định tắt glass.
- Tương phản: kiểm tra WCAG AA cho chữ trên nền gradient ở điểm sáng nhất của gradient; chữ dùng `onPrimaryContainer` theo màu giữa, không theo màu đầu.
- `ArtifactThemeState` / `RichRenderView`: truyền màu chính của pack, không truyền gradient.
- Máy tầm trung (như Motorola edge 2021): test riêng ở mức "Đầy đủ" để xem tụt khung hình.

### 7.6. Lộ trình chèn thêm
- Sau Lớp A+B: thêm `GradientSpec` và nền gradient (rẻ, ít rủi ro).
- Cùng lúc Lớp C: nâng `shimmerOutline` thành `Modifier.themedBorder(...)`, áp cho composer, chip, thẻ tool.
- Lớp D: hạt lấp lánh và mức "Đầy đủ".
