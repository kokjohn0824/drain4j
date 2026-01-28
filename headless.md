# 在打印模式下启用文件修改
agent -p --force "将此代码重构为现代 ES6+ 语法"

# 不使用 --force 时,仅提议更改而不应用
agent -p "为此文件添加 JSDoc 注释"  # 不会修改文件

# 批量处理并实际修改文件
find src/ -name "*.js" | while read file; do
  agent -p --force "为 $file 添加完整 JSDoc 注释"
done
使用 --output-format json 进行结构化分析：
#!/bin/bash
# simple-code-review.sh - 基础代码审查脚本

echo "开始代码审查..."

# 审查最近的更改
agent -p --force --output-format text \
  "审查最近的代码更改并提供以下反馈：
  - 代码质量和可读性
  - 潜在的 bug 或问题
  - 安全性考虑
  - 最佳实践合规性

  提供具体的改进建议并写入 review.txt"

if [ $? -eq 0 ]; then
  echo "✅ 代码审查已完成"
else
  echo "❌ 代码审查失败"
  exit 1
fi
使用 --output-format stream-json 进行消息级别进度跟踪，或添加 --stream-partial-output 以增量流式传输变更内容：
#!/bin/bash
# stream-progress.sh - 实时跟踪进度

echo "🚀 开始流式处理..."

# 实时跟踪进度
accumulated_text=""
tool_count=0
start_time=$(date +%s)

agent -p --force --output-format stream-json --stream-partial-output \
  "分析项目结构并在 analysis.txt 中生成摘要报告" | \
  while IFS= read -r line; do
    
    type=$(echo "$line" | jq -r '.type // empty')
    subtype=$(echo "$line" | jq -r '.subtype // empty')
    
    case "$type" in
      "system")
        if [ "$subtype" = "init" ]; then
          model=$(echo "$line" | jq -r '.model // "unknown"')
          echo "🤖 使用模型: $model"
        fi
        ;;
        
      "assistant")
        # 累积增量文本以实现流畅的进度显示
        content=$(echo "$line" | jq -r '.message.content[0].text // empty')
        accumulated_text="$accumulated_text$content"
        
        # 显示实时进度(每次字符增量时更新)
        printf "\r📝 生成中: %d 字符" ${#accumulated_text}
        ;;

      "tool_call")
        if [ "$subtype" = "started" ]; then
          tool_count=$((tool_count + 1))

          # 提取工具信息
          if echo "$line" | jq -e '.tool_call.writeToolCall' > /dev/null 2>&1; then
            path=$(echo "$line" | jq -r '.tool_call.writeToolCall.args.path // "unknown"')
            echo -e "\n🔧 工具 #$tool_count: 创建 $path"
          elif echo "$line" | jq -e '.tool_call.readToolCall' > /dev/null 2>&1; then
            path=$(echo "$line" | jq -r '.tool_call.readToolCall.args.path // "unknown"')
            echo -e "\n📖 工具 #$tool_count: 读取 $path"
          fi

        elif [ "$subtype" = "completed" ]; then
          # 提取并显示工具结果
          if echo "$line" | jq -e '.tool_call.writeToolCall.result.success' > /dev/null 2>&1; then
            lines=$(echo "$line" | jq -r '.tool_call.writeToolCall.result.success.linesCreated // 0')
            size=$(echo "$line" | jq -r '.tool_call.writeToolCall.result.success.fileSize // 0')
            echo "   ✅ 已创建 $lines 行 ($size 字节)"
          elif echo "$line" | jq -e '.tool_call.readToolCall.result.success' > /dev/null 2>&1; then
            lines=$(echo "$line" | jq -r '.tool_call.readToolCall.result.success.totalLines // 0')
            echo "   ✅ 已读取 $lines 行"
          fi
        fi
        ;;

      "result")
        duration=$(echo "$line" | jq -r '.duration_ms // 0')
        end_time=$(date +%s)
        total_time=$((end_time - start_time))

        echo -e "\n\n🎯 完成,耗时 ${duration}ms (总计 ${total_time}s)"
        echo "📊 最终统计: $tool_count 个工具,生成 ${#accumulated_text} 字符"
        ;;
    esac
  done

# Analyze an image
agent -p "Analyze this image and describe what you see: ./screenshot.png"

# Process multiple media files
agent -p "Compare these two images and identify differences: ./before.png ./after.png"

# 结合文件路径与文本指令
agent -p "查看 src/app.ts 中的代码和 designs/homepage.png 中的设计稿，提出改进建议以匹配设计。"

詳細可參考 
https://cursor.com/cn/docs/cli/headless#-5
