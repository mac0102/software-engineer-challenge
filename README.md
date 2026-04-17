# Hello CLI - Spring Boot + MySQL

Luu y: file CSV thuc te qua lon nen khong dua len Git, vui long tu override/copy file `ad_data.csv` that vao thu muc root project truoc khi chay.

## Muc tieu

Ung dung CLI import du lieu CSV vao MySQL theo luong:
`CSV stream -> parse tung dong -> batch (config) -> JdbcTemplate.batchUpdate -> MySQL`

## 1) Yeu cau tren may local

Can cai duy nhat:
- Docker Desktop (co Docker Engine + Docker Compose)

Khong can cai rieng:
- Java
- Maven
- MySQL

## 2) Chuan bi du lieu dau vao

- Dat file `ad_data.csv` o thu muc goc project (cung cap voi `docker-compose.yml`).
- Neu doi ten file, cap nhat command trong `docker-compose.yml`:
  - service `app` -> `command` -> `--input=/app/<ten-file>.csv`
- Batch size mac dinh: `10000` (config `app.import.batch-size`)

## 3) Build va chay bang Docker (local)

Chay lenh tai root project:

```bash
docker compose up --build
```

Docker se:
- Kéo/cai dat image can thiet cho Java + Maven + MySQL
- Build app container tu `Dockerfile`
- Khoi dong MySQL container
- Cho MySQL healthy roi moi chay app container de import CSV

Override batch size khi chay Docker:
- Sua ENV `APP_IMPORT_BATCH_SIZE` trong `docker-compose.yml`
- Vi du: `APP_IMPORT_BATCH_SIZE: 20000`

## 4) Kiem tra log import

Xem log runtime:

```bash
docker compose logs -f app
```

Ban se thay:
- log tien do import theo batch
- tong ket sau khi import xong
- loi parse/insert kem so dong CSV

Loi import duoc ghi vao file:
- `logs/csv-import.log` (tren may local, da map volume `./logs:/app/logs`)

## 5) Dung he thong

```bash
docker compose down
```

Neu muon xoa ca data MySQL volume:

```bash
docker compose down -v
```

## 6) Cau hinh ket noi MySQL

Mac dinh duoc khai bao trong `src/main/resources/application.properties`:
- `spring.datasource.url`
- `spring.datasource.username`
- `spring.datasource.password`

Password mac dinh:
- `spring.datasource.password=${SPRING_DATASOURCE_PASSWORD:123456}`

## 7) Thu vien va toi uu da ap dung

- Apache Commons CSV de doc file theo streaming
- `JdbcTemplate.batchUpdate` de batch insert
- Batch size mac dinh: `10000` (`app.import.batch-size`)
- CSV field rong -> luu `NULL`
- Commit theo tung batch
- JDBC URL da bat:
  - `rewriteBatchedStatements=true`
  - `useServerPrepStmts=true`
  - `cachePrepStmts=true`

Override batch size bang CLI (Spring Boot args):

```bash
mvn spring-boot:run -Dspring-boot.run.arguments="--input=ad_data.csv --app.import.batch-size=20000"
```

## 8) Bang du lieu tao trong MySQL

Ung dung se tao bang `advertising_performance` neu chua ton tai, voi schema:
- `campaign_id` string (`VARCHAR(100)`)
- `date` string (`VARCHAR(20)`)
- `impressions` integer (`INT`)
- `clicks` integer (`INT`)
- `spend` float (`DOUBLE`)
- `conversions` integer (`INT`)

Sau khi import xong, app se:
- tao/refresh bang `aggregate_data`
- xuat 2 file report:
  - `reports/top10_ctr.csv`: Top 10 campaign co CTR cao nhat
  - `reports/top10_cpa.csv`: Top 10 campaign co CPA thap nhat

Ket qua benchmark:
- Thoi gian xu ly cho tep 1GB la `11m 55.857s` voi batch `20000`.
