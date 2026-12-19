(() => {
  const days = ["Pazar","Pazartesi","Salı","Çarşamba","Perşembe","Cuma","Cumartesi"];
  const months = ["Ocak","Şubat","Mart","Nisan","Mayıs","Haziran","Temmuz","Ağustos","Eylül","Ekim","Kasım","Aralık"];
  const clock = document.getElementById("clock"), date = document.getElementById("date");
  const pad = n => String(n).padStart(2, "0");
  function tick() {
    const d = new Date();
    clock.textContent = pad(d.getHours()) + ":" + pad(d.getMinutes());
    date.textContent = days[d.getDay()] + ", " + d.getDate() + " " + months[d.getMonth()];
  }
  tick(); setInterval(tick, 1000);

  const apps = [
    ["Dosyalar","#3fa0f0","#2463c9",["files","nautilus","klasor"]],
    ["Firefox","#ff9a3c","#e0442f",["web","tarayici","browser"]],
    ["Terminal","#4b4f5c","#22252e",["konsol","console","shell","xterm"]],
    ["Ayarlar","#9aa3b5","#5d6577",["settings","sistem","tercihler"]],
    ["Müzik","#ff5b8a","#c6265b",["music","rhythmbox","şarkı"]],
    ["Fotoğraflar","#ffcc4d","#f08a24",["photos","resim","galeri"]],
    ["Takvim","#ff6b5b","#d43a2f",["calendar","ajanda"]],
    ["Hesap Makinesi","#f2b04a","#d9822b",["calculator","hesap"]],
    ["Metin Düzenleyici","#6cd4a0","#2f9a6a",["text editor","gedit","not"]],
    ["Visual Studio Code","#3fb4f2","#1572c4",["vsc","vscode","kod","code"]],
    ["LibreOffice Yazı","#4f8fe0","#2b5bb0",["writer","belge","word"]],
    ["Disk Çözümleyici","#b07cf2","#6b3fd6",["baobab","disk usage"]],
    ["Ekran Görüntüsü","#5fd0e6","#2a8fb0",["screenshot"]],
    ["Telegram","#47b5f0","#1d8ad1",["mesaj","chat"]],
    ["GIMP","#a08a6b","#6b5a45",["resim düzenle","image editor"]],
    ["Yazılım","#ff8f5b","#e05a2f",["software","mağaza","store","uygulama"]],
  ];
  // Same rules as the launcher: fold Turkish letters, prefer prefix > word start > substring > initials > keywords
  const fold = s => s.toLocaleLowerCase("tr").replace(/ı/g,"i").replace(/ş/g,"s").replace(/ğ/g,"g")
    .replace(/ü/g,"u").replace(/ö/g,"o").replace(/ç/g,"c").normalize("NFD").replace(/[\u0300-\u036f]/g,"");
  function score(app, q) {
    const n = fold(app[0]);
    if (n === q) return 1000;
    if (n.startsWith(q)) return 800 - n.length;
    if (n.split(/\s+/).some(w => w.startsWith(q))) return 600 - n.length;
    if (n.includes(q)) return 400 - n.indexOf(q);
    const initials = n.split(/\s+/).map(w => w[0]).join("");
    if (q.length > 1 && initials.startsWith(q)) return 300;
    if (app[3].some(k => fold(k).includes(q))) return 200;
    return -1;
  }
  const list = document.getElementById("demo-apps"), input = document.getElementById("demo-q"), note = document.getElementById("demo-note");
  const noteText = note.textContent;
  let shown = [], sel = 0;
  function render() {
    const q = fold(input.value.trim());
    shown = q ? apps.map(a => [a, score(a, q)]).filter(x => x[1] >= 0).sort((a, b) => b[1] - a[1]).map(x => x[0]) : apps.slice(0, 12);
    sel = 0;
    list.replaceChildren();
    if (!shown.length) {
      const li = document.createElement("li"); li.className = "empty";
      li.textContent = "“" + input.value.trim() + "” ile eşleşen uygulama yok. Başka bir ad ya da kısaltma deneyin.";
      list.append(li); return;
    }
    shown.forEach((a, i) => {
      const li = document.createElement("li");
      if (q && i === 0) li.className = "sel";
      const ic = document.createElement("span"); ic.className = "ic"; ic.setAttribute("aria-hidden", "true");
      ic.style.background = "linear-gradient(150deg," + a[1] + "," + a[2] + ")";
      ic.textContent = a[0][0];
      li.append(ic, document.createTextNode(a[0]));
      list.append(li);
    });
  }
  input.addEventListener("input", render);
  input.addEventListener("keydown", e => {
    if (e.key === "Enter" && shown.length && input.value.trim()) {
      e.preventDefault();
      note.textContent = "Gerçek başlatıcıda şimdi " + shown[sel][0] + " açılırdı.";
      note.classList.add("flash");
      setTimeout(() => { note.textContent = noteText; note.classList.remove("flash"); }, 2600);
    } else if ((e.key === "ArrowDown" || e.key === "ArrowUp") && input.value.trim() && shown.length) {
      e.preventDefault();
      sel = (sel + (e.key === "ArrowDown" ? 1 : shown.length - 1)) % shown.length;
      [...list.children].forEach((li, i) => li.classList.toggle("sel", i === sel));
    }
  });
  render();

  const tabs = [...document.querySelectorAll('[role="tab"]')];
  function select(t) {
    tabs.forEach(b => {
      const on = b === t;
      b.setAttribute("aria-selected", on); b.tabIndex = on ? 0 : -1;
      document.getElementById(b.getAttribute("aria-controls")).hidden = !on;
    });
    t.focus();
  }
  tabs.forEach((t, i) => {
    t.addEventListener("click", () => select(t));
    t.addEventListener("keydown", e => {
      if (e.key === "ArrowRight") select(tabs[(i + 1) % tabs.length]);
      if (e.key === "ArrowLeft") select(tabs[(i + tabs.length - 1) % tabs.length]);
    });
  });
  if (/Android/i.test(navigator.userAgent)) select(tabs[2]), document.activeElement.blur();
})();
