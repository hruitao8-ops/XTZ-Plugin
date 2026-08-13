(function () {
  "use strict";

  var pages = {
    "#/home": "docs/README.md",
    "#/install": "docs/安装部署.md",
    "#/commands": "docs/命令大全.md",
    "#/config": "docs/配置文件详解.md",
    "#/tasks": "docs/任务编写指南.md",
    "#/update": "docs/自动更新.md",
    "#/faq": "docs/常见问题FAQ.md"
  };
  var content = document.getElementById("content");
  var sidebar = document.querySelector(".sidebar");
  var menuButton = document.querySelector(".menu-button");

  function activeNav(hash) {
    document.querySelectorAll(".sidebar nav a").forEach(function (link) {
      link.classList.toggle("active", link.getAttribute("href") === hash);
    });
  }

  function rewriteLinks() {
    content.querySelectorAll("a[href$='.md']").forEach(function (link) {
      var title = link.getAttribute("href").replace(/^.*\//, "").replace(".md", "");
      Object.keys(pages).some(function (hash) {
        if (pages[hash].indexOf(title + ".md") !== -1) {
          link.setAttribute("href", hash);
          return true;
        }
        return false;
      });
    });
  }

  function load() {
    var hash = window.location.hash || "#/home";
    var file = pages[hash] || pages["#/home"];
    if (!pages[hash]) {
      window.location.hash = "#/home";
      return;
    }
    activeNav(hash);
    sidebar.classList.remove("open");
    content.innerHTML = '<div class="loading">正在加载文档…</div>';

    fetch(file, { cache: "no-cache" })
      .then(function (response) {
        if (!response.ok) throw new Error("HTTP " + response.status);
        return response.text();
      })
      .then(function (markdown) {
        if (!window.marked) throw new Error("Markdown 组件未加载");
        content.innerHTML = marked.parse(markdown, { gfm: true, breaks: false });
        rewriteLinks();
        document.title = (content.querySelector("h1") || {}).textContent || "XTZ 插件 Wiki";
        content.focus();
        window.scrollTo(0, 0);
      })
      .catch(function (error) {
        content.innerHTML = "<h1>文档加载失败</h1><p>请检查 docs 文件是否已完整上传，或稍后刷新页面。</p><pre><code>" + error.message + "</code></pre>";
      });
  }

  menuButton.addEventListener("click", function () {
    sidebar.classList.toggle("open");
  });
  window.addEventListener("hashchange", load);
  load();
}());
