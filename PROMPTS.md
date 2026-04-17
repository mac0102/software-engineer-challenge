# PROMPTS

1. tạo một ứng dụng dòng lệnh (CLI) đơn giản say "hello" sử dụng java spring boot có kết nối cơ sở dữ liệu mysql config ở local

2. viết docker file để cài java mysql maven

3. tách ra cho tôi ra thành docker-compose.yml để chạy app và MySQL theo chuẩn 2 container

4. tôi sẽ chuẩn bị dữ liệu đầu vào từ file ad_data.csv để import dữ liệu vào database
- đọc file csv dạng streaming dùng thư viện Apache Commons CSV
- field file CSV rỗng thì lưu db null
- Batch insert vào MySQL dùng JdbcTemplate.batchUpdate
- tối ưu mysql bật config batch insert, tắt index trong lúc import, commit theo batch
- log ra lỗi khi đọc đến dòng nào và lưu vào file log
kiến trúc tổng thể có dạng CSV (stream) ->parse từng dòng -> batch (1000) -> JdbcTemplate.batchInsert->MySQL
start dữ liệu đầu vào cũng dùng dòng lệnh CLI

5. cấu trúc file csv như sau:
@ad_data.csv (1-4)
tạo table advertising performance trong database
và sửa lại code với
campaign_id string
date string
impressions integer
clicks integer
spend float
conversions integer

6. có check được file ad_data.csv có bao nhiêu dòng được không?

7. ý tôi là dòng có dữ liệu, bỏ qua các dòng không có data

8. tôi không thấy có file log check lại việc log dữ liệu

9. có 26,843,544 records trong file csv thì batch 1000 khá thấp, nếu server có 4GB ram thì batch là bao nhiêu?

10. đưa batch size thành config (app.import.batch-size) trong application.properties
set mặc định 10000
và cho phép override qua env/CLI khi chạy Docker.
sửa cho tôi

11. tạo cho tôi một table aggregate_data tổng hợp:
campaign_id
total_impressions
total_clicks
total_spend
total_conversions
CTR = total_clicks / total_impressions
CPA = total_spend / total_conversions
nếu total_impressions = 0 hoặc total_conversions = 0 thì trả ra null
với campaign_id là duy nhất
thêm dữ liệu cho table này đọc từ table advertising_performance sau khi advertising_performance đã có toàn bộ dữ liệu
function viết riêng với phần đọc dữ liệu
tối ưu bằng cách:
- đánh index cho campaign_id trong bảng advertising_performance, phải đánh sau khi đã insert dữ liệu đầy đủ
- dùng sql để insert dữ liệu bằng một câu query duy nhất

12. sau khi chạy lại app thì không thấy tạo table aggregate_data

13. cuối cùng tạo cho tôi 2 file top10_ctr.csv Top 10 campaigns với CTR cao nhất, và top10_cpa.csv Top 10 campaigns với CPA thấp nhất lấy dữ liệu từ table aggregate_data

14. - đặt log tính thời gian bắt đầu từ lúc đọc file csv đến khi kết thúc Import completed và log ra file
- thêm thông báo đang xử lý tạo table aggregate_data và thêm data cho aggregate_data

15. check lại aggregate_data không có data

16. từ startedAt, finishedAt mất bao nhiêu lâu log ra cho tôi

17. ý tôi là log luôn trong code

18. top10_ctr.csv top10_cpa.csv chưa được xuất ra trong code local của tôi

19. 11m 55.857s vẫn khá lâu check lại luồng và đưa ra thêm giải pháp tối ưu nhanh hơn nữa, không code đưa ra giải pháp trước

20. xuất các câu hỏi của tôi ra file PROMPTS.md dạng text
