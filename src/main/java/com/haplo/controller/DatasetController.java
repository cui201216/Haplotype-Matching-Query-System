package com.haplo.controller; // 1. 确保包名正确

import com.haplo.common.Result;
import com.haplo.entity.Dataset;
import com.haplo.repository.DatasetRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController // 2. 必须有这个注解，否则不返回数据
@RequestMapping("/dataset") // 3. 定义一级路径
@CrossOrigin(origins = "http://localhost:5173", allowCredentials = "true")
public class DatasetController {

    @Autowired
    private DatasetRepository datasetRepository;

    private static final String CPP_EXE_PATH = "/home/cui/wmStats";

    // --- 新增：获取位点统计信息 ---
    @GetMapping("/{id}/stats")
    public Result<Map<String, Object>> getStats(@PathVariable Long id) {
        // 1. 先检查数据库里有没有这个数据集
        Dataset dataset = datasetRepository.findById(id).orElse(null);
        if (dataset == null) {
            return Result.error("找不到该数据集");
        }
        String inputFilePath = dataset.getFilePath();
        String statsFilePath = inputFilePath + ".stats";
        File statsFile = new File(statsFilePath);

        // 2. 判断统计文件是否存在
        // 如果不存在，说明还没跑过分析，需要调用 C++
        if (!statsFile.exists()) {
            try {
                // --- 开始调用 C++ ---
                // 构造命令: ./wmFSPBWT -i input.vcf -s input.vcf.stats -B 64 ...
                // 注意：这里的参数必须和你 C++ main 函数解析的参数一致
                List<String> command = new ArrayList<>();
                command.add(CPP_EXE_PATH);
                command.add("-i");
                command.add(inputFilePath);
                command.add("-s"); // 假设你的 C++ 支持 -s 指定统计输出文件
                command.add(statsFilePath);

                System.out.println("正在执行 C++ 命令: " + String.join(" ", command));

                ProcessBuilder pb = new ProcessBuilder(command);
                pb.directory(new File("/home/cui/uploads/")); // 设置工作目录
                pb.redirectErrorStream(true); // 合并错误流到输出流，方便调试

                Process process = pb.start();

                // 读取 C++ 的所有输出 (包括标准输出和错误输出)
                StringBuilder outputLog = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        outputLog.append(line).append("\n");
                        System.out.println("[C++ Log]: " + line); // 实时打印到控制台
                    }
                }
                // 等待 C++ 执行完毕
                int exitCode = process.waitFor();
                if (exitCode != 0) {
                    // 【关键】把 C++ 的报错信息返回给前端，或者打印出来
                    System.err.println("C++ 执行失败，详细日志:\n" + outputLog.toString());
                    return Result.error("统计算法失败(Code " + exitCode + "): " + outputLog.toString());
                }

                // 更新数据库状态为 "已分析" (1)
                dataset.setStatus(1);
                datasetRepository.save(dataset);

            } catch (Exception e) {
                e.printStackTrace();
                return Result.error("调用算法引擎出错: " + e.getMessage());
            }
        }

        // 3. 读取生成的 stats 文件并解析
        try {
            Map<String, Object> stats = parseStatsFile(statsFilePath);
            return Result.success(stats);
        } catch (IOException e) {
            e.printStackTrace();
            return Result.error("解析统计文件失败");
        }
        // 2. 构造模拟统计数据 (等你 C++ 跑通了，这里要改成读取 C++ 的输出文件)
//        Map<String, Object> stats = new HashMap<>();
//        stats.put("haplotypeCount", 2048);    // 单倍型条数 (M)
//        stats.put("siteLength", 50000);       // 序列长度 (N)
//        stats.put("allele0", 850000);         // Ref 位点数
//        stats.put("allele1", 120000);         // Alt 位点数
//        stats.put("multiAllelic", 5000);      // 多等位位点
//        stats.put("missing", 25000);          // 缺失位点
//
//        return Result.success(stats);
    }

    private Map<String, Object> parseStatsFile(String filePath) throws IOException {
        Map<String, Object> stats = new HashMap<>();

        // 读取文件每一行
        List<String> lines = Files.readAllLines(Paths.get(filePath));

        for (String line : lines) {
            // 假设格式是 key=value 或者 key: value
            // 去除空格
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;

            String[] parts = line.split("[=:]"); // 按 = 或 : 分割
            if (parts.length >= 2) {
                String key = parts[0].trim();
                String valueStr = parts[1].trim();

                // 尝试转成数字，转不了就存字符串
                try {
                    if (valueStr.contains(".")) {
                        stats.put(key, Double.parseDouble(valueStr));
                    } else {
                        stats.put(key, Long.parseLong(valueStr));
                    }
                } catch (NumberFormatException e) {
                    stats.put(key, valueStr);
                }
            }
        }
        return stats;
    }
    // --- 新增：处理文件上传 ---
    @PostMapping("/upload")
    public Result<Dataset> upload(@RequestParam("file") MultipartFile file) {
        if (file.isEmpty()) {
            return Result.error("文件不能为空");
        }

        // 1. 定义保存路径 (你的 D 盘目录)
        String uploadDir = "/home/cui/uploads";
        File dir = new File(uploadDir);
        if (!dir.exists()) {
            dir.mkdirs(); // 如果文件夹不存在就创建它
        }

        try {
            String originalFilename = file.getOriginalFilename();

            // 【关键修改】使用 (父目录, 文件名) 的构造方式
            // Java 会自动处理中间的斜杠，不管你 parentPath 结尾有没有 /
            File destFile = new File(dir, originalFilename);

            // 保存文件
            file.transferTo(destFile);

            // 打印一下最终路径，方便调试
            System.out.println("最终保存路径: " + destFile.getAbsolutePath());
            // 3. 将文件信息保存到数据库
            Dataset dataset = new Dataset();
            dataset.setDatasetName(originalFilename);
            dataset.setFilePath(destFile.getAbsolutePath());
            dataset.setStatus(0); // 0 代表待分析
            dataset.setUploadTime(LocalDateTime.now());
            dataset.setUserId(getCurrentUserId());
            dataset.setIsPublic(0); // 【重要】默认上传都是私有的

            Dataset savedDataset = datasetRepository.save(dataset);

            return Result.success(savedDataset);
        } catch (IOException e) {
            e.printStackTrace();
            return Result.error("文件保存失败: " + e.getMessage());
        }
    }

    // 对应 GET /api/dataset/list
    @GetMapping("/list")
    public Result<List<Dataset>> list() {
        Long currentUserId = getCurrentUserId(); // 获取当前登录用户ID

        // 调用刚才写的混合查询方法
        List<Dataset> list = datasetRepository.findUserVisibleDatasets(currentUserId);

        return Result.success(list);
    }

    /**
     * 【临时方法】获取当前登录用户ID
     * 暂时返回固定值 1，用于测试数据库隔离逻辑
     */
    private Long getCurrentUserId() {
        // 假设当前登录的是 ID 为 1 的用户
        // 等你测试通了，再改成方案二的真实逻辑
        return 1L;
    }

    // 简单的测试接口 (防止数据库没数据时 list 是空的看不出来)
    @GetMapping("/hello")
    public String hello() {
        return "Backend is working!";
    }
}