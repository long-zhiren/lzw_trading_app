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
import java.io.DataOutputStream;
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
import java.util.UUID;

/**
 * 主界面 Activity
 * 提供"导入交割单"和"截图导入"按钮，以及"查看交易记录"入口
 */
public class MainActivity extends AppCompatActivity {
    // 文件选择器请求码
    private static final int REQUEST_CODE_PICK_FILE = 1001;
    // 图片选择器请求码（截图导入）
    private static final int REQUEST_CODE_PICK_IMAGE = 1002;
    // 后端服务器地址
    private static final String SERVER_URL = "http://43.110.46.186:3000";
    // OCR 服务地址
    private static final String OCR_URL = "http://43.110.46.186:5000/api/ocr/trades";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        // 设置版本号显示
        android.widget.TextView tvVersion = findViewById(R.id.tv_version);
        tvVersion.setText("v" + com.tradingsync.BuildConfig.VERSION_NAME);

        // 绑定导入交割单按钮
        Button btnImport = findViewById(R.id.btn_import);
        btnImport.setOnClickListener(v -> openFilePicker());

        // 绑定截图导入按钮
        Button btnScreenshot = findViewById(R.id.btn_screenshot_import);
        btnScreenshot.setOnClickListener(v -> openImagePicker());

        // 绑定查看交易记录按钮
        Button btnViewTrades = findViewById(R.id.btn_view_trades);
        btnViewTrades.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, TradeListActivity.class);
            startActivity(intent);
        });
    }

    /**
     * 打开系统文件选择器，选取 CSV 文件
     */
    private void openFilePicker() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        String[] mimeTypes = {"text/csv", "text/plain", "application/vnd.ms-excel"};
        intent.putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes);
        startActivityForResult(Intent.createChooser(intent, "选择同花顺交割单CSV文件"), REQUEST_CODE_PICK_FILE);
    }

    /**
     * 打开系统图片选择器，选取长截图
     */
    private void openImagePicker() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(Intent.createChooser(intent, "选择交易截图"), REQUEST_CODE_PICK_IMAGE);
    }

    /**
     * 文件/图片选择回调处理
     */
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != Activity.RESULT_OK || data == null) return;

        Uri uri = data.getData();
        if (uri == null) return;

        if (requestCode == REQUEST_CODE_PICK_FILE) {
            new Thread(() -> processAndUpload(uri)).start();
        } else if (requestCode == REQUEST_CODE_PICK_IMAGE) {
            new Thread(() -> processScreenshotOcr(uri)).start();
        }
    }

    /**
     * 截图 OCR 完整流程：上传图片 -> 解析结果 -> 上传交易 -> 跳转列表
     */
    private void processScreenshotOcr(Uri uri) {
        try {
            // 1. multipart/form-data 上传到 OCR 接口
            String boundary = UUID.randomUUID().toString();
            URL url = new URL(OCR_URL);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setUseCaches(false);
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(60000);

            DataOutputStream dos = new DataOutputStream(conn.getOutputStream());
            // 写入 image 字段
            dos.writeBytes("--" + boundary + "\r\n");
            dos.writeBytes("Content-Disposition: form-data; name=\"image\"; filename=\"screenshot.jpg\"\r\n");
            dos.writeBytes("Content-Type: image/jpeg\r\n\r\n");

            InputStream is = getContentResolver().openInputStream(uri);
            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = is.read(buffer)) != -1) {
                dos.write(buffer, 0, bytesRead);
            }
            is.close();
            dos.writeBytes("\r\n");
            dos.writeBytes("--" + boundary + "--\r\n");
            dos.flush();
            dos.close();

            int responseCode = conn.getResponseCode();
            if (responseCode != HttpURLConnection.HTTP_OK) {
                showToast("OCR 服务返回错误: " + responseCode);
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

            // 2. 解析 OCR 返回的 trades 数组
            JSONObject ocrResp = new JSONObject(sb.toString());
            JSONArray trades = ocrResp.optJSONArray("trades");
            int total = ocrResp.optInt("total", 0);
            int errors = ocrResp.optInt("errors", 0);

            if (trades == null || trades.length() == 0) {
                showToast("OCR 未识别到交易记录（错误数: " + errors + "）");
                return;
            }

            // 3. 上传识别结果到 /api/trades/upload
            uploadTrades(trades);

            // 4. 提示成功条数并跳转到交易列表
            final int successCount = trades.length();
            runOnUiThread(() -> {
                Toast.makeText(MainActivity.this,
                        "OCR 识别成功！共 " + successCount + " 条，错误 " + errors + " 条",
                        Toast.LENGTH_LONG).show();
                // 自动跳转到交易列表页
                Intent intent = new Intent(MainActivity.this, TradeListActivity.class);
                startActivity(intent);
            });

        } catch (Exception e) {
            showToast("截图导入失败: " + e.getMessage());
        }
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

            OutputStream os = conn.getOutputStream();
            os.write(trades.toString().getBytes(StandardCharsets.UTF_8));
            os.flush();
            os.close();

            int responseCode = conn.getResponseCode();
            if (responseCode == HttpURLConnection.HTTP_OK) {
                BufferedReader br = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                StringBuilder respSb = new StringBuilder();
                String respLine;
                while ((respLine = br.readLine()) != null) {
                    respSb.append(respLine);
                }
                br.close();
                JSONObject resp = new JSONObject(respSb.toString());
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

    // ========== 以下为原有 CSV 导入逻辑，保持不变 ==========

    private void processAndUpload(Uri uri) {
        try {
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

            String headerLine = lines.get(0);
            if (headerLine.startsWith("\uFEFF")) {
                headerLine = headerLine.substring(1);
            }
            String[] headers = headerLine.split(",");
            Map<String, Integer> fieldMap = buildFieldMap(headers);

            if (!fieldMap.containsKey("date") || !fieldMap.containsKey("stockCode")
                    || !fieldMap.containsKey("direction") || !fieldMap.containsKey("price")
                    || !fieldMap.containsKey("quantity")) {
                showToast("CSV 表头缺少必要字段，请检查文件格式");
                return;
            }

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

            uploadTrades(jsonArray);
        } catch (Exception e) {
            showToast("解析文件失败: " + e.getMessage());
        }
    }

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

    private JSONObject parseRow(String[] fields, Map<String, Integer> fieldMap) {
        try {
            JSONObject obj = new JSONObject();
            obj.put("date", getField(fields, fieldMap, "date"));
            obj.put("stockCode", getField(fields, fieldMap, "stockCode"));
            obj.put("stockName", fieldMap.containsKey("stockName")
                    ? getField(fields, fieldMap, "stockName") : "");
            obj.put("direction", getField(fields, fieldMap, "direction"));
            obj.put("price", Double.parseDouble(getField(fields, fieldMap, "price")));
            obj.put("quantity", Integer.parseInt(getField(fields, fieldMap, "quantity").replace(".00", "")));
            double amount = fieldMap.containsKey("amount")
                    ? Double.parseDouble(getField(fields, fieldMap, "amount"))
                    : obj.getDouble("price") * obj.getInt("quantity");
            obj.put("amount", amount);
            return obj;
        } catch (Exception e) {
            return null;
        }
    }

    private String getField(String[] fields, Map<String, Integer> fieldMap, String key) {
        int index = fieldMap.get(key);
        if (index < fields.length) {
            return fields[index].trim();
        }
        return "";
    }

    private void showToast(final String message) {
        runOnUiThread(() -> Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show());
    }
}
