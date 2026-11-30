package com.tradingsync;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 交易记录列表页
 * 从服务端 /api/trades 获取数据并展示
 */
public class TradeListActivity extends AppCompatActivity {

    private static final String SERVER_URL = "http://43.110.46.186:3000";

    private TextView tvLoading;
    private TextView tvEmpty;
    private ListView lvTrades;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_trade_list);

        tvLoading = findViewById(R.id.tv_loading);
        tvEmpty = findViewById(R.id.tv_empty);
        lvTrades = findViewById(R.id.lv_trades);

        loadTrades();
    }

    /**
     * 后台线程加载交易记录
     */
    private void loadTrades() {
        runOnUiThread(() -> {
            tvLoading.setVisibility(View.VISIBLE);
            tvEmpty.setVisibility(View.GONE);
            lvTrades.setVisibility(View.GONE);
        });

        new Thread(() -> {
            try {
                URL url = new URL(SERVER_URL + "/api/trades");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);

                int responseCode = conn.getResponseCode();
                if (responseCode != HttpURLConnection.HTTP_OK) {
                    showToast("获取交易记录失败: " + responseCode);
                    showEmpty();
                    conn.disconnect();
                    return;
                }

                BufferedReader br = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line);
                }
                br.close();
                conn.disconnect();

                JSONArray jsonArray = new JSONArray(sb.toString());
                List<TradeItem> trades = new ArrayList<>();
                for (int i = 0; i < jsonArray.length(); i++) {
                    JSONObject obj = jsonArray.getJSONObject(i);
                    TradeItem item = new TradeItem();
                    item.date = obj.optString("date", "");
                    item.stockCode = obj.optString("stockCode", "");
                    item.stockName = obj.optString("stockName", "");
                    item.direction = obj.optString("direction", "");
                    item.price = obj.optDouble("price", 0);
                    item.quantity = obj.optInt("quantity", 0);
                    item.amount = obj.optDouble("amount", 0);
                    trades.add(item);
                }

                runOnUiThread(() -> {
                    tvLoading.setVisibility(View.GONE);
                    if (trades.isEmpty()) {
                        tvEmpty.setVisibility(View.VISIBLE);
                        lvTrades.setVisibility(View.GONE);
                    } else {
                        tvEmpty.setVisibility(View.GONE);
                        lvTrades.setVisibility(View.VISIBLE);
                        lvTrades.setAdapter(new TradeAdapter(trades));
                    }
                });

            } catch (Exception e) {
                showToast("网络请求失败: " + e.getMessage());
                showEmpty();
            }
        }).start();
    }

    private void showEmpty() {
        runOnUiThread(() -> {
            tvLoading.setVisibility(View.GONE);
            tvEmpty.setVisibility(View.VISIBLE);
            lvTrades.setVisibility(View.GONE);
        });
    }

    private void showToast(final String message) {
        runOnUiThread(() -> Toast.makeText(TradeListActivity.this, message, Toast.LENGTH_LONG).show());
    }

    /**
     * 交易记录数据模型
     */
    static class TradeItem {
        String date;
        String stockCode;
        String stockName;
        String direction;
        double price;
        int quantity;
        double amount;
    }

    /**
     * ListView 适配器
     */
    class TradeAdapter extends BaseAdapter {
        private final List<TradeItem> items;

        TradeAdapter(List<TradeItem> items) {
            this.items = items;
        }

        @Override
        public int getCount() { return items.size(); }

        @Override
        public TradeItem getItem(int position) { return items.get(position); }

        @Override
        public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            ViewHolder holder;
            if (convertView == null) {
                convertView = getLayoutInflater().inflate(R.layout.item_trade, parent, false);
                holder = new ViewHolder();
                holder.tvDate = convertView.findViewById(R.id.tv_date);
                holder.tvDirection = convertView.findViewById(R.id.tv_direction);
                holder.tvStockCode = convertView.findViewById(R.id.tv_stock_code);
                holder.tvStockName = convertView.findViewById(R.id.tv_stock_name);
                holder.tvPrice = convertView.findViewById(R.id.tv_price);
                holder.tvQuantity = convertView.findViewById(R.id.tv_quantity);
                holder.tvAmount = convertView.findViewById(R.id.tv_amount);
                convertView.setTag(holder);
            } else {
                holder = (ViewHolder) convertView.getTag();
            }

            TradeItem item = getItem(position);
            holder.tvDate.setText(item.date);
            holder.tvDirection.setText(item.direction);
            // 买入显示红色，卖出显示绿色
            if ("买入".equals(item.direction) || "buy".equalsIgnoreCase(item.direction)) {
                holder.tvDirection.setTextColor(0xFFE53935);
            } else {
                holder.tvDirection.setTextColor(0xFF43A047);
            }
            holder.tvStockCode.setText(item.stockCode);
            holder.tvStockName.setText(item.stockName);
            holder.tvPrice.setText(String.format(Locale.CHINA, "价:%.2f", item.price));
            holder.tvQuantity.setText(String.format(Locale.CHINA, "量:%d", item.quantity));
            holder.tvAmount.setText(String.format(Locale.CHINA, "额:%.2f", item.amount));

            return convertView;
        }
    }

    static class ViewHolder {
        TextView tvDate;
        TextView tvDirection;
        TextView tvStockCode;
        TextView tvStockName;
        TextView tvPrice;
        TextView tvQuantity;
        TextView tvAmount;
    }
}
