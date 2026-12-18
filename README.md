# NBK UI & Physics Bridge (Fabric Server-Side Mod · MC 26.2+)

Server-side Fabric mod đồng hành cùng hệ sinh thái Datapack **Ngũ Bộ Khúc (`NBK_Core`)**, **Client Vanilla (Java & Bedrock/Geyser) không cần cài mod**:

- **Wave 3A — Movement Physics Engine (`setVelocity`):** Xử lý Lướt 3 Thức / Né Đòn (Tap `Shift` ≤ 0.25s + WASD hoặc `Ctrl`) & Khinh Công 3 Đoạn / Đằng Không / Thăng Không / Lạc Địa Đạp bằng vận tốc vật lý thật (`setDeltaMovement`), 0 giật, 0 rubberband.
- **Wave 3A — Dual Combat Engine:**
  - **Skill Bar Phụ (5 ô Chiêu Thức)** tách hoàn toàn khỏi 9 ô Hotbar Vanilla, tự bật thông minh khi cầm Vũ Khí/Pháp Bảo NBK.
  - **Combo Đánh Thường (`L-L-L`, `L-L-R`, `R-L-L`)** theo nhịp chuột trong cửa sổ `1.2s`.
- **Wave 3B — Circular Abode Guard (0-TPS):** Bảo vệ Động Phủ hình tròn chuẩn trên sự kiện Fabric (chặn phá/đặt block, mở rương, tấn công entity bảo hộ) mà không cần `gamemode adventure` hay cài mod Flan.
- **Wave 3C — Dual-Backend Virtual Chest GUI:** Tự ưu tiên Polymer/SGUI nếu server có cài, tự fallback mượt sang `VirtualChestMenu` 54 ô thuần Fabric/Vanilla (xóa `chest_minecart`), kèm tự nhận diện `Floodgate` để làm gọn tiêu đề cho người chơi Bedrock PE.

## Lệnh Admin & Tích Hợp (`/nbkbridge`)
- `/nbkbridge status` — Kiểm tra trạng thái 4 module, Polymer/SGUI và Floodgate.
- `/nbkbridge reload` — Nạp lại `config/nbk_ui_bridge.json`.
- `/nbkbridge gui open <hub|shop|auction|bag|skills>` — Mở Giao Diện Ảo 54 ô trực tiếp.
- `/nbkbridge skill <next|prev|cast|toggle>` — Xoay / tung chiêu / bật-tắt Chế Độ Chiến Đấu.
