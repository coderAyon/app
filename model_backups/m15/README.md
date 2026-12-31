# ShieldGuard Study Mode `m15` Model Backup

Previous production Study Mode model (`m15`, trained on ~5,712–5,787 direct labeled titles), preserved outside `app/src/main/resources/` so it does **not** increase APK size.

## Files & SHA-256

| File | Size (bytes) | SHA-256 |
|---|---:|---|
| `study_language_model.bin` | `35,091,259` | `E7B3B7362A5256F43F8972B37FFE81413A88FC1C2CE064746776A2A36CD391BE` |
| `study_model.bin` | `32,776` | `0BD2D9B520EA8964BDB89C371554222171D6522D8F1040F2E10E7BBF32B71C8F` |

Active production model (`m17`, `b=+1.80` + `lin17_3e6`, 19,355 direct gold / 187,785 master pool) in `app/src/main/resources/`:

| File | Size (bytes) | SHA-256 |
|---|---:|---|
| `study_language_model.bin` | `35,091,259` | `3B23BF077621A6E6ECDC1F120BEB7DAD5F767E93BDDB7F759150342567F6EB8B` |
| `study_model.bin` | `32,776` | `04A427C079ABB17508B7AFE797372911907A70C817F6CA81C16DAA7CC5D631C5` |

## Restore `m15`

```powershell
Copy-Item model_backups\m15\study_language_model.bin app\src\main\resources\study_language_model.bin -Force
Copy-Item model_backups\m15\study_model.bin app\src\main\resources\study_model.bin -Force
```

Also preserved via git rollback tag `rollback-37c1a87` (`37c1a87`).
