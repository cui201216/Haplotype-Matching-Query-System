package com.haplo.controller; // 1. 确保包名正确

import com.haplo.common.Result;
import com.haplo.entity.Dataset;
import com.haplo.repository.DatasetRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartFile;
import java.io.File;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

@RestController // 2. 必须有这个注解，否则不返回数据
@RequestMapping("/dataset") // 3. 定义一级路径
@CrossOrigin(origins = "http://localhost:5173", allowCredentials = "true")
public class DatasetController {

    @Autowired
    private DatasetRepository datasetRepository;


    // --- 新增：获取位点统计信息 ---
    @GetMapping("/{id}/stats")
    public Result<Map<String, Object>> getStats(@PathVariable Long id) {
        // 1. 先检查数据库里有没有这个数据集
        Dataset dataset = datasetRepository.findById(id).orElse(null);
        if (dataset == null) {
            return Result.error("找不到该数据集");
        }

        // 2. 构造模拟统计数据 (等你 C++ 跑通了，这里要改成读取 C++ 的输出文件)
        Map<String, Object> stats = new HashMap<>();
        stats.put("haplotypeCount", 2048);    // 单倍型条数 (M)
        stats.put("siteLength", 50000);       // 序列长度 (N)
        stats.put("allele0", 850000);         // Ref 位点数
        stats.put("allele1", 120000);         // Alt 位点数
        stats.put("multiAllelic", 5000);      // 多等位位点
        stats.put("missing", 25000);          // 缺失位点

        return Result.success(stats);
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
        List<Dataset> list = datasetRepository.findAll();
        return Result.success(list);
    }

    // 简单的测试接口 (防止数据库没数据时 list 是空的看不出来)
    @GetMapping("/hello")
    public String hello() {
        return "Backend is working!";
    }
}