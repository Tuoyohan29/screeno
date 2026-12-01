' Screeno (secours) : lance le serveur sans fenetre, depuis le dossier de ce script.
Set sh = CreateObject("WScript.Shell")
Set fso = CreateObject("Scripting.FileSystemObject")
sh.CurrentDirectory = fso.GetParentFolderName(WScript.ScriptFullName)
sh.Run "node server.js", 0, False   ' pas de redirection : le fichier serait verrouille par la 1re instance (server.js ecrit deja screeno.log)
