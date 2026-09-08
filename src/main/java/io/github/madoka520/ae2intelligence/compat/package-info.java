/**
 * 可选第三方模组的联动桥：每个类对应一个 optional 模组，holder 内部类隔离类加载
 * （模组缺失时零触碰），未安装时调用方一律拿到降级结果（null/false）。
 */
package io.github.madoka520.ae2intelligence.compat;
