package com.tradingsync;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 主界面 Activity
 * 提供"导入交割单"按钮，选取同花顺 CSV 文件并上传到后端服务器
 */
public class MainActivity extends AppCompatActivity {

    // 文件选择器请求码
    private static final int REQUEST_CODE_PICK_FILE = 1001;

    // 后端服务器地址（部署时修改为实际 IP）
    private static final String SERVER_URL = "http://43.110.46.186:3000";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // 绑定导入按钮点击事件
        Button btnImport = findViewById(R.id.btn_import);
        btnImport.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openFilePicker();
            }
        });
    }

    /**
     * 打开系统文件选择器，选取 CSV 文件
     */
    private void openFilePicker() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        // 优先选择文本和 CSV 类型
        String[] mimeTypes = {"text/csv", "text/plain", "application/vnd.ms-excel"};
        intent.putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes);
        startActivityForResult(Intent.createChooser(intent, "选择同花顺交割单CSV文件"), REQUEST_CODE_PICK_FILE);
    }

    /**
     * 文件选择回调处理
     */
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQUEST_CODE_PICK_FILE && resultCode == Activity.RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri != null) {
                // 在后台线程中解析并上传，避免阻塞 UI
                new Thread(() -> processAndUpload(uri)).start();
            }
        }
    }

    /**
     * 解析 CSV 文件并上传交易记录到后端
     * @param uri 选中文件的 URI
     */
    private void processAndUpload(Uri uri) {
        try {
            // 读取文件内容，兼容 UTF-8 BOM
            InputStream inputStream = getContentResolver().openInputStream(uri);
            BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8));

            List<String> lines = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line);
            }
            reader.close();

            if (lines.size() < 2) {
                showToast("CSV 文件为空或格式不正确");
                return;
            }

            // 解析表头，建立字段名到列索引的映射（模糊匹配）
            String headerLine = lines.get(0);
            // 去除可能的 BOM 字符
            if (headerLine.startsWith("\uFEFF")) {
                headerLine = headerLine.substring(1);
            }
            String[] headers = headerLine.split(",");
            Map<String, Integer> fieldMap = buildFieldMap(headers);

            // 校验必要字段是否存在
            if (!fieldMap.containsKey("date") || !fieldMap.containsKey("stockCode")
                    || !fieldMap.containsKey("direction") || !fieldMap.containsKey("price")
                    || !fieldMap.containsKey("quantity")) {
                showToast("CSV 表头缺少必要字段，请检查文件格式");
                return;
            }

            // 逐行解析数据行，构建 JSON 数组
            JSONArray jsonArray = new JSONArray();
            for (int i = 1; i < lines.size(); i++) {
                String dataLine = lines.get(i).trim();
                if (dataLine.isEmpty()) continue;

                String[] fields = dataLine.split(",");
                JSONObject record = parseRow(fields, fieldMap);
                if (record != null) {
                    jsonArray.put(record);
                }
            }

            if (jsonArray.length() == 0) {
                showToast("未解析到有效的交易记录");
                return;
            }

            // 调用后端接口上传
            uploadTrades(jsonArray);

        } catch (Exception e) {
            showToast("解析文件失败: " + e.getMessage());
        }
    }

    /**
     * 根据表头字段名模糊匹配，建立标准字段到列索引的映射
     * 支持同花顺交割单常见的多种表头写法
     */
    private Map<String, Integer> buildFieldMap(String[] headers) {
        Map<String, Integer> map = new HashMap<>();
        for (int i = 0; i < headers.length; i++) {
            String h = headers[i].trim();
            if (h.contains("成交日期") || h.contains("日期") || h.equals("date")) {
                map.put("date", i);
            } else if (h.contains("证券代码") || h.contains("股票代码") || h.contains("代码") || h.equals("stockCode")) {
                map.put("stockCode", i);
            } else if (h.contains("证券名称") || h.contains("股票名称") || h.contains("名称") || h.equals("stockName")) {
                map.put("stockName", i);
            } else if (h.contains("操作") || h.contains("方向") || h.contains("买卖") || h.equals("direction")) {
                map.put("direction", i);
            } else if (h.contains("成交价格") || h.contains("价格") || h.contains("成交价") || h.equals("price")) {
                map.put("price", i);
            } else if (h.contains("成交数量") || h.contains("数量") || h.contains("成交量") || h.equals("quantity")) {
                map.put("quantity", i);
            } else if (h.contains("成交金额") || h.contains("金额") || h.contains("成交额") || h.equals("amount")) {
                map.put("amount", i);
            }
        }
        return map;
    }

    /**
     * 解析单行 CSV 数据为标准交易记录 JSON 对象
     */
    private JSONObject parseRow(String[] fields, Map<String, Integer> fieldMap) {
        try {
            JSONObject obj = new JSONObject();

            // 提取日期
            obj.put("date", getField(fields, fieldMap, "date"));
            // 提取股票代码
            obj.put("stockCode", getField(fields, fieldMap, "stockCode"));
            // 提取股票名称，若缺失则填空字符串
            obj.put("stockName", fieldMap.containsKey("stockName")
                    ? getField(fields, fieldMap, "stockName") : "");
            // 提取方向（买入/卖出）
            obj.put("direction", getField(fields, fieldMap, "direction"));
            // 提取价格
            obj.put("price", Double.parseDouble(getField(fields, fieldMap, "price")));
            // 提取数量
            obj.put("quantity", Integer.parseInt(getField(fields, fieldMap, "quantity").replace(".00", "")));
            // 提取金额，若缺失则用价格×数量计算
            double amount = fieldMap.containsKey("amount")
                    ? Double.parseDouble(getField(fields, fieldMap, "amount"))
                    : obj.getDouble("price") * obj.getInt("quantity");
            obj.put("amount", amount);

            return obj;
        } catch (Exception e) {
            // 解析失败的行跳过，不影响其他记录
            return null;
        }
    }

    /**
     * 安全获取指定字段的值，防止数组越界
     */
    private String getField(String[] fields, Map<String, Integer> fieldMap, String key) {
        int index = fieldMap.get(key);
        if (index < fields.length) {
            return fields[index].trim();
        }
        return "";
    }

    /**
     * 使用 HttpURLConnection 将交易记录 POST 到后端服务器
     */
    private void uploadTrades(JSONArray trades) {
        try {
            URL url = new URL(SERVER_URL + "/api/trades/upload");
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);

            // 写入 JSON 请求体
            OutputStream os = conn.getOutputStream();
            os.write(trades.toString().getBytes(StandardCharsets.UTF_8));
            os.flush();
            os.close();

            int responseCode = conn.getResponseCode();
            if (responseCode == HttpURLConnection.HTTP_OK) {
                // 读取响应内容
                BufferedReader br = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String respLine;
                while ((respLine = br.readLine()) != null) {
                    sb.append(respLine);
                }
                br.close();

                // 解析响应中的插入条数
                JSONObject resp = new JSONObject(sb.toString());
                int inserted = resp.optInt("inserted", 0);
                int skipped = resp.optInt("skipped", 0);
                showToast("上传成功！新增 " + inserted + " 条，跳过重复 " + skipped + " 条");
            } else {
                showToast("上传失败，服务器返回: " + responseCode);
            }

            conn.disconnect();
        } catch (Exception e) {
            showToast("网络请求失败: " + e.getMessage());
        }
    }

    /**
     * 在主线程显示 Toast 提示
     */
    private void showToast(final String message) {
        runOnUiThread(() -> Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show());
    }
}
