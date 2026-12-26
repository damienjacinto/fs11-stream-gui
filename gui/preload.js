// What the window of a video can ask of the main process
"use strict";
const { contextBridge, ipcRenderer } = require("electron");

contextBridge.exposeInMainWorld("app", {
  film: () => ipcRenderer.invoke("film"),
  open: (order) => ipcRenderer.invoke("open", order),
  tell: (name, details) => ipcRenderer.send("event", name, details),
  window: (action) => ipcRenderer.send("window", action),
  onFavorite: (listener) => ipcRenderer.on("favorite", (event, isFavorite) => listener(isFavorite)),
});
