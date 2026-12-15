SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

CREATE TABLE IF NOT EXISTS `health_case` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '健康病例ID',
  `user_id` int NOT NULL COMMENT '创建用户ID',
  `case_name` varchar(120) NOT NULL COMMENT '病例名称',
  `pen_name` varchar(120) NOT NULL COMMENT '栏舍/猪群名称',
  `age_stage` varchar(100) DEFAULT NULL COMMENT '日龄或生长阶段',
  `total_count` int NOT NULL COMMENT '存栏数量',
  `status` varchar(20) NOT NULL DEFAULT 'ACTIVE' COMMENT '病例状态：ACTIVE/CLOSED',
  `current_risk_level` varchar(20) DEFAULT NULL COMMENT '当前风险级别（后续阶段使用）',
  `latest_summary` text DEFAULT NULL COMMENT '最新摘要（后续阶段使用）',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_health_case_user_created` (`user_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='猪群健康病例';

CREATE TABLE IF NOT EXISTS `health_event` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '健康事件ID',
  `case_id` bigint NOT NULL COMMENT '所属健康病例ID',
  `event_type` varchar(30) NOT NULL DEFAULT 'INITIAL' COMMENT '事件类型',
  `event_time` datetime NOT NULL COMMENT '事件发生时间',
  `payload_json` json NOT NULL COMMENT '健康信息JSON',
  `risk_level` varchar(20) DEFAULT NULL COMMENT '风险级别（后续阶段使用）',
  `ai_summary` text DEFAULT NULL COMMENT 'AI摘要（后续阶段使用）',
  `ai_advice` text DEFAULT NULL COMMENT 'AI建议（后续阶段使用）',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_health_event_case_time` (`case_id`, `event_time`),
  CONSTRAINT `fk_health_event_case` FOREIGN KEY (`case_id`) REFERENCES `health_case` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='猪群健康事件';

SET FOREIGN_KEY_CHECKS = 1;
