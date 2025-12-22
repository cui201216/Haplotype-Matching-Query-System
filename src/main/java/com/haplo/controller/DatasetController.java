package com.haplo.controller; // 1. 确保包名正确

import com.haplo.common.Result;
import com.haplo.entity.Dataset;
import com.haplo.repository.DatasetRepository;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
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

    //private static final String CPP_EXE_PATH = "/home/cui/wmStats";

    @Value("${haplo.tool.fspbwt-path}")
    private String wmFspbwtPath;

    @Value("${haplo.tool.stats-path}")
    private String wmStatsPath;

    @Value("${haplo.path.result-dir}")
    private String resultDirect;

    @Value("${haplo.path.upload-dir}")
    private String uploadDir;

    /**
     * 执行 In-Panel (面板内) 模式查询
     * 只需要指定长度 L，不需要上传 query 文件
     */
    @PostMapping("/{id}/run-query-in")
    public Result<String> runInPanelQuery(
            @PathVariable Long id,
            @RequestParam(value = "length", defaultValue = "1800") Integer length
    ) {
        // 1. 获取参考面板
        Dataset refDataset = datasetRepository.findById(id).orElse(null);
        if (refDataset == null) return Result.error("参考面板不存在");

        // 2. 准备目录 (使用注入的配置变量)
        File dir = new File(resultDirect);
        if (!dir.exists()) dir.mkdirs();

        String timestamp = String.valueOf(System.currentTimeMillis());
        // 结果文件名: in_result_时间戳.out
        String resultFileName = "in_result_" + timestamp + ".out";
        File resultDiskFile = new File(dir, resultFileName);

        try {
            // 3. 构造 C++ 命令
            // 格式: ./wmFSPBWT -i panel.macs -m in -B 64 -f 2 -l 1800 -o result.out
            List<String> command = new ArrayList<>();
            command.add(wmFspbwtPath); // 使用注入的配置路径

            command.add("-i"); command.add(refDataset.getFilePath()); // 参考面板
            command.add("-o"); command.add(resultDiskFile.getAbsolutePath()); // 输出文件

            command.add("-m"); command.add("in");  // 【关键】模式改为 in
            command.add("-B"); command.add("64");
            command.add("-f"); command.add("2");
            command.add("-l"); command.add(String.valueOf(length));

            System.out.println("执行面板内匹配: " + String.join(" ", command));

            // 4. 执行命令
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(dir);
            pb.redirectErrorStream(true);
            Process process = pb.start();

            // 记录日志
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    System.out.println("[C++ In-Panel]: " + line);
                }
            }

            int exitCode = process.waitFor();
            if (exitCode != 0) {
                return Result.error("算法执行失败，错误码: " + exitCode);
            }
            // ====== 【核心修改部分】开始 ======
            // 检查结果文件大小，如果是空的 (0字节)，手动写入提示信息
            if (resultDiskFile.length() == 0) {
                System.out.println("检测到结果文件为空 (可能无匹配结果)，写入默认提示...");
                try (FileWriter writer = new FileWriter(resultDiskFile)) {
                    writer.write("没有合适的匹配");
                } catch (IOException e) {
                    System.err.println("写入默认提示失败: " + e.getMessage());
                }
            }
            // ====== 【核心修改部分】结束 ======
            System.out.println("期待的结果文件绝对路径: " + resultDiskFile.getAbsolutePath());
            System.out.println("结果文件存在吗: " + resultDiskFile.exists());

            return Result.success(resultFileName);

        } catch (Exception e) {
            e.printStackTrace();
            return Result.error("系统错误: " + e.getMessage());
        }
    }
    /**
     * 执行 Out-Panel 模式查询
     * 参数：
     * id: 参考面板(Reference)的ID
     * queryFile: 用户上传的查询文件
     * length: 查询长度 L (默认 1800)
     */
    @PostMapping("/{id}/run-query")
    public Result<String> runQuery(
            @PathVariable Long id,
            @RequestParam("queryFile") MultipartFile queryFile,
            @RequestParam(value = "length", defaultValue = "1800") Integer length
    ) {
        // 1. 获取参考面板信息 (作为 -i)
        Dataset refDataset = datasetRepository.findById(id).orElse(null);
        if (refDataset == null) return Result.error("参考面板不存在");

        // 2. 准备目录
        File resultDir = new File(resultDirect);
        if (!resultDir.exists()) resultDir.mkdirs();

        // 准备临时查询文件路径 (存 query.vcf)
        String timestamp = String.valueOf(System.currentTimeMillis());
        String queryFileName = "query_" + timestamp + "_" + queryFile.getOriginalFilename();
        File queryDiskFile = new File(resultDir, queryFileName);

        // 准备输出结果文件路径 (作为 -o)
        // 结果文件名: result_时间戳.out
        String resultFileName = "result_" + timestamp + ".out";
        File resultDiskFile = new File(resultDir, resultFileName);

        try {
            // 3. 保存用户上传的 Query 文件
            queryFile.transferTo(queryDiskFile);

            // 4. 构造 C++ 命令
            // 参考: ./wmFSPBWT -i panel.macs -m out -q query.macs -B 64 -f 2 -l 1800 -o result.out
            List<String> command = new ArrayList<>();
            command.add(wmFspbwtPath);

            command.add("-i"); command.add(refDataset.getFilePath()); // 参考面板
            command.add("-q"); command.add(queryDiskFile.getAbsolutePath()); // 查询文件
            command.add("-o"); command.add(resultDiskFile.getAbsolutePath()); // 输出文件

            command.add("-m"); command.add("out"); // 外部查询模式
            command.add("-B"); command.add("64");  // 默认 64
            command.add("-f"); command.add("2");   // 你要求的默认 2
            command.add("-l"); command.add(String.valueOf(length)); // 查询长度

            System.out.println("执行匹配命令: " + String.join(" ", command));

            // 5. 执行命令
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(resultDir);
            pb.redirectErrorStream(true); // 合并错误流
            Process process = pb.start();

            // 记录日志
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    System.out.println("[C++]: " + line);
                }
            }

            int exitCode = process.waitFor();
            if (exitCode != 0) {
                return Result.error("匹配算法执行失败，错误码: " + exitCode);
            }

            // 6. 执行成功，返回生成的“结果文件名”，供前端下载
            // 注意：不要返回绝对路径，只返回文件名即可，防止安全风险
            return Result.success(resultFileName);

        } catch (Exception e) {
            e.printStackTrace();
            return Result.error("系统错误: " + e.getMessage());
        } finally {
            // (可选) 删除上传的临时 query 文件，只保留 result 文件
            if (queryDiskFile.exists()) queryDiskFile.delete();
        }
    }


    /**
     * 下载结果文件接口
     */
    @GetMapping("/download/result")
    public void downloadResult(@RequestParam("fileName") String fileName, HttpServletResponse response) {



// Java
// 在 runInPanelQuery 中，在执行完 process.waitFor() 后打印文件路径和存在性

        System.out.println("下载请求，fileName=" + fileName + "，resultDirect=" + resultDirect);
        File file = new File(resultDirect, fileName);
        System.out.println("尝试访问文件: " + file.getAbsolutePath() + "，exists=" + file.exists());


        try {
            // 安全检查：防止下载 ../../../etc/passwd 这种文件
            if (fileName.contains("..") || fileName.contains("/")) {
                response.setStatus(403);
                return;
            }

            //File file = new File(resultDirect, fileName);
            if (!file.exists()) {
                response.setStatus(404);
                return;
            }

            // 设置响应头，强制浏览器下载
            response.setContentType("application/octet-stream");
            response.setHeader("Content-Disposition", "attachment; filename=" + fileName);

            // 流传输
            try (FileInputStream fis = new FileInputStream(file);
                 OutputStream os = response.getOutputStream()) {
                byte[] buffer = new byte[4096];
                int len;
                while ((len = fis.read(buffer)) != -1) {
                    os.write(buffer, 0, len);
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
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
                command.add(wmStatsPath);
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
        //String originalFilename = file.getOriginalFilename(); // 用户看到的文件名，例如 "sample.vcf"
        String rawFilename = file.getOriginalFilename();
        // 2. ---【核心修改1：查重】---
        // 调用 Repository 检查：是否有同名的公共文件，或者我自己已经上传过同名文件
        Long currentUserId = getCurrentUserId();
        boolean isDuplicate = datasetRepository.existsDuplicate(rawFilename, currentUserId);

        if (isDuplicate) {
            // 如果重复，直接拒绝，不再进行后续保存操作
            return Result.error("上传失败：检测到文件已存在（与公共数据集重复，或您已上传过该文件）");
        }
        File dir = new File(uploadDir);
        if (!dir.exists()) {
            dir.mkdirs(); // 如果文件夹不存在就创建它
        }

        try {
            String storageFileName = currentUserId + "_" + rawFilename;
            File destFile = new File(dir, storageFileName);
            file.transferTo(destFile);

            System.out.println("磁盘物理文件路径: " + destFile.getAbsolutePath());

            // 4. 保存数据库记录
            Dataset dataset = new Dataset();

            // 【关键点】：数据库里存给用户看名字，还是原文件名！
            // 这样用户在列表里看到的还是 "sample.vcf"，而不是 "1_sample.vcf"
            dataset.setDatasetName(rawFilename);

            // 但是文件路径要存真实的磁盘路径
            dataset.setFilePath(destFile.getAbsolutePath());

            dataset.setStatus(0);
            dataset.setUploadTime(LocalDateTime.now());
            dataset.setUserId(currentUserId);
            dataset.setIsPublic(0); // 默认为私有

            Dataset savedDataset = datasetRepository.save(dataset);

            return Result.success(savedDataset);
        } catch (IOException e) {
            e.printStackTrace();
            return Result.error("文件保存失败: " + e.getMessage());
        }
    }

    // ... 其他引用保持不变 ...

    /**
     * 删除数据集
     * 权限规则：
     * 1. root 用户：可以删除任何数据
     * 2. 普通用户：
     * - 只能删除自己的数据 (dataset.userId == currentUserId)
     * - 不能删除公共数据 (dataset.isPublic == 1)
     */
    @DeleteMapping("/{id}")
    public Result<String> deleteDataset(@PathVariable Long id) {
        // 1. 获取当前登录用户信息 (模拟逻辑，实际应从 Token/Session 获取)
        Long currentUserId = getCurrentUserId();
        String currentUsername = getCurrentUsername(); // 需要你需要新增这个方法模拟获取用户名

        // 2. 查找数据集
        Dataset dataset = datasetRepository.findById(id).orElse(null);
        if (dataset == null) {
            return Result.error("数据集不存在");
        }

        // 3. --- 核心权限校验逻辑 ---

        // 判断是否是超级管理员 (假设用户名是 "root" 或者 ID 是 0)
        boolean isRoot = "root".equals(currentUsername);

        if (isRoot) {
            //如果是 root，拥有最高权限，直接放行，不做后续检查
        } else {
            // --- 普通用户检查 ---

            // A. 检查是否是公共数据集
            if (dataset.getIsPublic() != null && dataset.getIsPublic() == 1) {
                return Result.error("权限不足：无法删除公共数据集");
            }

            // B. 检查是否是自己的数据
            if (!dataset.getUserId().equals(currentUserId)) {
                return Result.error("权限不足：只能删除自己上传的数据集");
            }
        }

        // 4. --- 执行删除操作 ---

        try {
            // A. 删除物理文件 (清理磁盘空间)
            File file = new File(dataset.getFilePath());
            if (file.exists()) {
                boolean deleted = file.delete();
                System.out.println("物理文件删除状态: " + deleted);
            }

            // B. (可选) 删除关联的 .stats 统计文件
            File statsFile = new File(dataset.getFilePath() + ".stats");
            if (statsFile.exists()) {
                statsFile.delete();
            }

            // C. 删除数据库记录
            datasetRepository.delete(dataset);

            return Result.success("删除成功");

        } catch (Exception e) {
            e.printStackTrace();
            return Result.error("删除失败: " + e.getMessage());
        }
    }

    // --- 模拟获取当前用户名的方法 ---
    private String getCurrentUsername() {
        // TODO: 实际项目中这里应该解析 Token 获取 username
        // 这里为了测试，你可以根据需要返回 "root" 或 "user"
        //return "user"; // 测试普通用户
         return "root"; // 测试管理员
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