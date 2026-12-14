package io.github.freesol916.qqmusicnoremind;

import android.app.Dialog;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * QQ音乐「流量提醒」弹窗拦截。
 *
 * 背景：QQ音乐 20.9.0.8 在移动数据下播放时会反复弹「流量提醒」，点「不再提醒」后
 * 客户端写入的抑制时间戳等于当前时刻，抑制窗口长度为 0，下次检测立即又弹。设置里的
 * 开关同样无效。所以这里直接拦：
 *
 *  1. Dialog.onCreate —— 判断标题命中「流量提醒」就打标记
 *  2. Dialog.show 之前 —— 已标记则 setResult 跳过，弹窗根本不出现
 *  3. Dialog.show 之后 —— 兜底，补点一次「不再提醒」再 dismiss，保证应用的
 *     内部状态也被推进，不会因为弹窗没走完流程而卡住
 *
 * 早期版本直接拦掉弹窗，应用会停在半截界面；所以第 3 步是必要的。
 */
public class HookEntry extends XposedModule {

    private static final String TAG = "QQMusicNoRemind";
    private static final String TARGET_PACKAGE = "com.tencent.qqmusic";

    /** 命中这些标题才算流量提醒弹窗。 */
    private static final String[] BLOCK_TITLES = {"流量提醒"};

    /** 这些按钮要替用户点掉，让应用自己走完「不再提醒」的流程。 */
    private static final String[] DISMISS_BUTTONS = {"不再提醒"};

    /** 被打过标记的 Dialog。弱引用，Dialog 回收后自动清掉。 */
    private static final Map<Dialog, Boolean> MARKED =
            Collections.synchronizedMap(new WeakHashMap<Dialog, Boolean>());

    @Override
    public void onPackageReady(PackageReadyParam param) {
        super.onPackageReady(param);
        String pkg = param.getPackageName();
        if (!TARGET_PACKAGE.equals(pkg)) {
            return;
        }
        log(3, TAG, "loaded in " + pkg);
        try {
            install(param.getClassLoader());
            log(3, TAG, "hooks installed");
        } catch (Throwable t) {
            log(6, TAG, "install failed: " + t, t);
        }
    }

    private void install(ClassLoader cl) throws Throwable {
        Class<?> dialogCls = Class.forName("android.app.Dialog", false, cl);

        // 1. onCreate 之后：判断是不是目标弹窗
        Method onCreate = dialogCls.getDeclaredMethod("onCreate", Bundle.class);
        onCreate.setAccessible(true);
        hook(onCreate)
                .setId("qqnoremind.mark")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    Object result = chain.proceed();
                    try {
                        Object self = chain.getThisObject();
                        if (self instanceof Dialog && isTargetDialog((Dialog) self)) {
                            MARKED.put((Dialog) self, Boolean.TRUE);
                            log(3, TAG, "marked dialog in onCreate");
                        }
                    } catch (Throwable t) {
                        log(5, TAG, "mark failed: " + t);
                    }
                    return result;
                });

        // 2/3. show：已标记的拦掉；show 之后兜底补点「不再提醒」
        Method show = dialogCls.getDeclaredMethod("show");
        show.setAccessible(true);
        hook(show)
                .setId("qqnoremind.block")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    Object self = chain.getThisObject();
                    if (!(self instanceof Dialog)) {
                        return chain.proceed();
                    }
                    Dialog dialog = (Dialog) self;

                    boolean marked = Boolean.TRUE.equals(MARKED.get(dialog));
                    boolean target = marked || isTargetDialog(dialog);
                    if (target && marked) {
                        // 已经确认过是目标弹窗，直接不显示
                        log(3, TAG, "blocked dialog before show");
                        return null;
                    }

                    Object result = chain.proceed();

                    if (target) {
                        try {
                            boolean clicked = clickDismissButton(dialog);
                            safeDismiss(dialog);
                            MARKED.remove(dialog);
                            log(3, TAG, "blocked dialog after show, dismissClicked=" + clicked);
                        } catch (Throwable t) {
                            log(5, TAG, "post-show handling failed: " + t);
                        }
                    }
                    return result;
                });
    }

    // ------------------------------------------------------------------ 判定

    /** 标题命中 BLOCK_TITLES 即认为是流量提醒弹窗。 */
    private boolean isTargetDialog(Dialog dialog) {
        try {
            View decor = getDecor(dialog);
            if (decor == null) {
                return false;
            }
            return containsAnyText(decor, BLOCK_TITLES, 0);
        } catch (Throwable t) {
            return false;
        }
    }

    private static View getDecor(Dialog dialog) {
        try {
            if (dialog.getWindow() == null) {
                return null;
            }
            return dialog.getWindow().getDecorView();
        } catch (Throwable t) {
            return null;
        }
    }

    /** 递归找含有关键字的文本。 */
    private static boolean containsAnyText(View view, String[] keys, int depth) {
        if (view == null || depth > 12) {
            return false;
        }
        if (view instanceof TextView) {
            CharSequence text = ((TextView) view).getText();
            if (text != null) {
                String s = text.toString();
                for (String key : keys) {
                    if (s.contains(key)) {
                        return true;
                    }
                }
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (containsAnyText(group.getChildAt(i), keys, depth + 1)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 找到「不再提醒」按钮并替用户点一下；返回是否点到了。 */
    private static boolean clickDismissButton(Dialog dialog) {
        View decor = getDecor(dialog);
        if (decor == null) {
            return false;
        }
        View button = findTextButton(decor, DISMISS_BUTTONS, 0);
        if (button == null) {
            return false;
        }
        try {
            return button.performClick();
        } catch (Throwable t) {
            return false;
        }
    }

    private static View findTextButton(View view, String[] keys, int depth) {
        if (view == null || depth > 12) {
            return null;
        }
        if (view instanceof TextView && view.isClickable()) {
            CharSequence text = ((TextView) view).getText();
            if (text != null) {
                String s = text.toString();
                for (String key : keys) {
                    if (s.contains(key)) {
                        return view;
                    }
                }
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findTextButton(group.getChildAt(i), keys, depth + 1);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static void safeDismiss(Dialog dialog) {
        try {
            if (dialog.isShowing()) {
                dialog.dismiss();
            }
        } catch (Throwable ignored) {
            // 弹窗已经被应用自己收掉
        }
    }
}
