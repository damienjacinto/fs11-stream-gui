// What the window of a video can ask of the main process
"use strict";
const { contextBridge, ipcRenderer } = require("electron");

contextBridge.exposeInMainWorld("app", {
  film: () => ipcRenderer.invoke("film"),
  open: (order) => ipcRenderer.invoke("open", order),
  tell: (name, details) => ipcRenderer.send("event", name, details),
  window: (action) => ipcRenderer.send("window", action),
  findTvs: () => ipcRenderer.invoke("find-tvs"),
  openTv: (id) => ipcRenderer.invoke("open-tv", id),
  loadOnTv: (options) => ipcRenderer.invoke("load-on-tv", options),
  controlTv: (action, value) => ipcRenderer.send("control-tv", action, value),
  onTv: (listener) => ipcRenderer.on("tv", (event, name, details) => listener(name, details)),
  onNext: (listener) => ipcRenderer.on("next", (event, title) => listener(title)),
  onFilm: (listener) => ipcRenderer.on("film", (event, film) => listener(film)),
  onRemote: (listener) => ipcRenderer.on("remote", (event, action, value) => listener(action, value)),
  onFavorite: (listener) => ipcRenderer.on("favorite", (event, isFavorite) => listener(isFavorite)),
});
