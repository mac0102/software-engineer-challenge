# PROMPTS.md

## User Questions

1. đọc và xử lý một file csv lớn 2 3 GB có những giải pháp nào

2. dùng data base nào nếu có bài toán xắp sếp và thống kê

3. tôi sử dụng java spring boot để đọc file csv lớn này và mysql để lưu lại data
giải pháp code nào của java spring đê đọc file lớn và import vào DB

4. tạo cho tôi một table aggregate_data tổng hợp:
campaign_id
total_impressions
total_clicks
total_spend
total_conversions
CTR = total_clicks / total_impressions
CPA = total_spend / total_conversions
nếu total_impressions = 0 hoặc total_conversions = 0 thì trả ra null
với campaign_id là duy nhất
thêm dữ liệu cho table này đọc từ table advertising_performance
với table advertising_performance rất lớn với 26,843,544 records
thì cách code như thế nào để tối ưu với số lượng campaign_id unique thấp tầm 50 bẳng ghi
