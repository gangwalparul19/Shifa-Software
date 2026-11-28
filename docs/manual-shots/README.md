# Screenshots for the per-role user manuals

The PDFs in `docs/pdf/` carry real screenshots of the app, one set per role. This folder holds the tool
that takes them and, on your machine, the pictures it made.

**Pictures and PDFs are not committed.** `.gitignore` excludes `docs/manual-shots/images/` and `docs/pdf/`, so only the tool files
below are in git, and no build or deploy includes the pictures or PDFs (the deploy scripts upload only the backend JAR and
`frontend/dist/admin/browser`). To get them on a fresh clone: re-take the pictures (steps below), then render the PDFs
(`docs\render-manual-pdfs.ps1`). Staff download the PDFs from the private S3 bucket; publish a new set with
`deploy\manuals-bucket.ps1 -UploadOnly`.

| File | What it is |
|---|---|
| `shots.json` | What to capture: the demo staff, sample accounts and orders to create, and for every role the pages to open, the manual section each picture belongs to, and its caption. |
| `capture-manual-shots.cjs` | Signs in as each role in a headless browser, opens each page and saves a PNG. |
| `images/<role>/*.png`, `images/<role>/index.json`, `images/_common/login.png` | The pictures and the list of what was captured (git-ignored; made by the capture script). The PDF script reads the `index.json` files. |

## Why a separate database

The pictures are taken against a **scratch** MySQL schema (`shifa_manual_shots`) that is built by Flyway from
the migrations, not against your normal `shifa_dashboard`. That keeps the demo staff and sample orders out of
your development data and means no real customer ever appears in a picture. The schema is thrown away afterwards.

## Re-taking the pictures

1. Install the browser driver once, outside the repository: `npm install puppeteer-core --prefix C:\shifa-shots`.
2. Build the admin app: `npm --prefix frontend run build:admin` (the tool serves `frontend/dist/admin/browser`).
3. Start the backend on the scratch schema and port 8081 (no mail, WhatsApp or courier calls):

   ```
   set "SPRING_DATASOURCE_URL=jdbc:mysql://localhost:3306/shifa_manual_shots?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Kolkata&characterEncoding=UTF-8"
   set SERVER_PORT=8081
   set MAIL_MODE=MOCK
   set WHATSAPP_MODE=MOCK
   set COURIER_MODE=MOCK
   set DB_PASSWORD=<your local MySQL password>
   mvn -f backend/pom.xml -DskipTests spring-boot:run "-Dspring-boot.run.workingDirectory=C:\shifa-shots\run"
   ```

   (A working directory other than `backend/` stops the git-ignored `local-secrets.properties` from being read, which is why the
   password is set here. There is no default password in the repository.)
4. Fix the demo data that the current code cannot read (see "Known data problem" below).
5. Take the pictures: `set NODE_PATH=C:\shifa-shots\node_modules` then
   `node docs\manual-shots\capture-manual-shots.cjs` (add `--roles=admin,ca` for some roles, `--skip-setup` to
   skip creating the demo staff and orders a second time).
6. Rebuild the PDFs: `powershell -NoProfile -ExecutionPolicy Bypass -File docs\render-manual-pdfs.ps1`.
7. Publish them: `powershell -NoProfile -ExecutionPolicy Bypass -File deploy\manuals-bucket.ps1 -UploadOnly`. The PDFs are
   served to staff from a private S3 bucket (`shifa-user-manuals`), not from the application server.
8. Stop the backend and drop the scratch schema: `DROP DATABASE shifa_manual_shots;`.

The demo staff are `demo.teamlead`, `demo.ca`, `demo.crm`, `demo.verifier` and `demo.counter` (password
`admin123`); the other roles use the seeded `admin`, `accountant`, `sales01` and `packer` accounts.

## Known data problem

Migration V51 seeds 40 demo orders (and V27 some leads) with the lead source `GOOGLE`, which the application
no longer has. On a database built only from the migrations the Orders list, the dashboard, Packing and several
reports then fail to load. For the pictures the scratch schema is repaired with
`UPDATE orders SET lead_source='OTHER' WHERE lead_source='GOOGLE'` (and the same on `leads`).
