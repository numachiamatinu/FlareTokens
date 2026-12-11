package dev.tmdevelopment.flaretokens.hook;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

public final class LuckPermsHook {
   private static final Set<UUID> LOADING = ConcurrentHashMap.newKeySet();
   private static final String[] KEYS = new String[]{"%luckperms_prefix%", "%luckperms_suffix%", "%luckperms_primary_group_name%"};
   private static Object manager;
   private static Method getUser;
   private static Method cachedData;
   private static Method metaData;
   private static Method prefix;
   private static Method suffix;
   private static Method primaryGroup;
   private static Object groups;
   private static Method getGroup;
   private static Method friendlyName;
   private static boolean broken;

   private LuckPermsHook() {
   }

   public static boolean installed() {
      Plugin lp = Bukkit.getPluginManager().getPlugin("LuckPerms");
      return lp != null && lp.isEnabled();
   }

   public static boolean load(Collection<UUID> ids, Runnable done) {
      if (ids != null && !ids.isEmpty() && installed()) {
         try {
            Class<?> provider = Class.forName("net.luckperms.api.LuckPermsProvider");
            Class<?> api = Class.forName("net.luckperms.api.LuckPerms");
            Class<?> users = Class.forName("net.luckperms.api.model.user.UserManager");
            Object lp = provider.getMethod("get").invoke(null);
            Object manager = api.getMethod("getUserManager").invoke(lp);
            Method isLoaded = users.getMethod("isLoaded", UUID.class);
            Method loadUser = users.getMethod("loadUser", UUID.class);
            List<CompletableFuture<?>> waits = new ArrayList<>();

            for (UUID id : ids) {
               if (id != null && !(Boolean)isLoaded.invoke(manager, id) && LOADING.add(id)) {
                  CompletableFuture<?> f = (CompletableFuture<?>)loadUser.invoke(manager, id);
                  waits.add(f.whenComplete((u, e) -> LOADING.remove(id)));
               }
            }

            if (waits.isEmpty()) {
               return false;
            } else {
               FlareTokens plugin = FlareTokens.get();
               AtomicBoolean ran = new AtomicBoolean();
               Runnable once = () -> {
                  if (ran.compareAndSet(false, true) && plugin.isEnabled()) {
                     done.run();
                  }
               };
               CompletableFuture.allOf(waits.toArray(new CompletableFuture[0])).whenComplete((v, e) -> {
                  if (plugin.isEnabled()) {
                     Sched.globalNext(once);
                  }
               });
               Sched.globalLater(60L, once);
               return true;
            }
         } catch (Throwable var13) {
            return false;
         }
      } else {
         return false;
      }
   }

   public static String fill(UUID id, String text) {
      if (id != null && text != null && text.indexOf("%luckperms_") >= 0 && !broken && installed()) {
         boolean any = false;

         for (String k : KEYS) {
            any |= text.contains(k);
         }

         if (!any) {
            return text;
         } else {
            try {
               if (getUser == null) {
                  Class<?> api = Class.forName("net.luckperms.api.LuckPerms");
                  Class<?> users = Class.forName("net.luckperms.api.model.user.UserManager");
                  Class<?> user = Class.forName("net.luckperms.api.model.user.User");
                  Class<?> cached = Class.forName("net.luckperms.api.cacheddata.CachedDataManager");
                  Class<?> meta = Class.forName("net.luckperms.api.cacheddata.CachedMetaData");
                  Object lp = Class.forName("net.luckperms.api.LuckPermsProvider").getMethod("get").invoke(null);
                  manager = api.getMethod("getUserManager").invoke(lp);
                  cachedData = user.getMethod("getCachedData");
                  metaData = cached.getMethod("getMetaData");
                  prefix = meta.getMethod("getPrefix");
                  suffix = meta.getMethod("getSuffix");
                  primaryGroup = user.getMethod("getPrimaryGroup");

                  try {
                     Class<?> groupManager = Class.forName("net.luckperms.api.model.group.GroupManager");
                     groups = api.getMethod("getGroupManager").invoke(lp);
                     getGroup = groupManager.getMethod("getGroup", String.class);
                     friendlyName = Class.forName("net.luckperms.api.model.PermissionHolder").getMethod("getFriendlyName");
                  } catch (Throwable var10) {
                     getGroup = null;
                  }

                  getUser = users.getMethod("getUser", UUID.class);
               }

               Object user = getUser.invoke(manager, id);
               if (user != null) {
                  Object meta = metaData.invoke(cachedData.invoke(user));
                  text = text.replace(KEYS[0], text(prefix.invoke(meta)));
                  text = text.replace(KEYS[1], text(suffix.invoke(meta)));
                  if (text.contains(KEYS[2])) {
                     text = text.replace(KEYS[2], groupName(text(primaryGroup.invoke(user))));
                  }

                  return text;
               } else {
                  for (String k : KEYS) {
                     text = text.replace(k, "");
                  }

                  return text;
               }
            } catch (Throwable var11) {
               broken = true;
               return text;
            }
         }
      } else {
         return text;
      }
   }

   private static String groupName(String name) {
      if (!name.isEmpty() && getGroup != null) {
         try {
            Object group = getGroup.invoke(groups, name);
            if (group != null) {
               Object friendly = friendlyName.invoke(group);
               if (friendly != null) {
                  return friendly.toString();
               }
            }
         } catch (Throwable var3) {
         }

         return name;
      } else {
         return name;
      }
   }

   private static String text(Object o) {
      return o == null ? "" : o.toString();
   }

   public static void reset() {
      manager = null;
      getUser = null;
      broken = false;
   }
}
