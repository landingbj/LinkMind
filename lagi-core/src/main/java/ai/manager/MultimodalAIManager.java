package ai.manager;

import ai.audio.adapter.IAudioAdapter;
import ai.audio.adapter.IAudioCloneAdapter;
import ai.common.ModelService;
import ai.common.pojo.Backend;
import ai.common.pojo.Driver;
import ai.config.ContextLoader;
import ai.config.pojo.ModelFunctions;
import ai.image.adapter.IImage2TextAdapter;
import ai.image.adapter.IImageGenerationAdapter;
import ai.image.adapter.ImageEnhanceAdapter;
import ai.llm.adapter.ILlmAdapter;
import ai.llm.routing.BringYourOwnKeyRouter;
import ai.llm.responses.ResponseProtocolUtil;
import ai.llm.service.BillingModelRegistry;
import ai.wrapper.IWrapper;
import ai.ocr.IOcr;
import ai.oss.UniversalOSS;
import ai.translate.adapter.TranslateAdapter;
import ai.video.adapter.Image2VideoAdapter;
import ai.video.adapter.Text2VideoAdapter;
import ai.video.adapter.Video2EnhanceAdapter;
import ai.video.adapter.Video2trackAdapter;
import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.util.StrUtil;
import com.google.common.collect.Lists;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class MultimodalAIManager {

    private static final Logger log = LoggerFactory.getLogger(MultimodalAIManager.class);

    public static void register(List<Backend> models, ModelFunctions modelFunctions) {
        if(models == null || models.isEmpty()) {
            return;
        }
        boolean tokenChargeEnabled = isTokenChargeEnabled(modelFunctions);
        if (tokenChargeEnabled) {
            BillingModelRegistry.refreshFromSaas();
        }
        List<ModelService> modelServices = convertModels2Services(models);
        if (tokenChargeEnabled) {
            BillingModelRegistry.logUnbillableConfiguredModels(modelServices.stream()
                    .filter(ILlmAdapter.class::isInstance)
                    .map(ModelService::getModel)
                    .filter(Objects::nonNull)
                    .flatMap(modelNames -> Arrays.stream(modelNames.split(",")))
                    .collect(Collectors.toList()));
        }
        modelServices.forEach(modelService -> {
            String modelListStr = modelService.getModel();
            List<String> modelNameList = Arrays.stream(modelListStr.split(",")).map(String::trim).collect(Collectors.toList());
            if(modelService instanceof ILlmAdapter) {
                registerChatModels(modelNameList, LlmManager.getInstance(), (ILlmAdapter) modelService, modelFunctions.getChat().getBackends());
                register(modelNameList, LlmInstructionManager.getInstance(), (ILlmAdapter) modelService, modelFunctions.getDoc2instruct());
                registerChatModels(modelNameList, Html2ContentManager.getInstance(), (ILlmAdapter) modelService, modelFunctions.getChat().getBackends());
            }
            if(modelService instanceof IAudioAdapter) {
                register(modelNameList, TTSManager.getInstance(), (IAudioAdapter) modelService, modelFunctions.getText2speech());
                register(modelNameList, ASRManager.getInstance(), (IAudioAdapter) modelService, modelFunctions.getSpeech2text());
            }
            if(modelService instanceof IAudioCloneAdapter) {
                register(modelNameList, SoundCloneManager.getInstance(), (IAudioCloneAdapter) modelService, modelFunctions.getSpeech2clone());
            }
            if(modelService instanceof IImage2TextAdapter) {
                register(modelNameList, Image2TextManger.getInstance(), (IImage2TextAdapter) modelService, modelFunctions.getImage2text());
            }
            if(modelService instanceof IImageGenerationAdapter) {
                register(modelNameList, ImageGenerationManager.getInstance(), (IImageGenerationAdapter) modelService, modelFunctions.getText2image());
            }
            if(modelService instanceof ImageEnhanceAdapter) {
                register(modelNameList, ImageEnhanceManager.getInstance(), (ImageEnhanceAdapter) modelService, modelFunctions.getImage2Enhance());
            }
            if(modelService instanceof Image2VideoAdapter) {
                register(modelNameList, Image2VideoManager.getInstance(), (Image2VideoAdapter) modelService, modelFunctions.getImage2video());
            }
            if(modelService instanceof IOcr) {
//                register(modelNameList, OcrManager.getInstance(), (IOcr) modelService, modelFunctions.getImage2ocr());
                register(modelNameList, OcrManager.getInstance(), (IOcr) modelService, modelFunctions.getDoc2orc());
                register(modelNameList, DocOcrManager.getInstance(), (IOcr) modelService, modelFunctions.getDoc2orc());
            }
            if(modelService instanceof Video2trackAdapter) {
                register(modelNameList, Video2TrackManager.getInstance(), (Video2trackAdapter) modelService, modelFunctions.getVideo2Track());
            }
            if(modelService instanceof Video2EnhanceAdapter) {
                register(modelNameList, Video2EnhanceManger.getInstance(), (Video2EnhanceAdapter) modelService, modelFunctions.getVideo2Enhance());
            }
            if(modelService instanceof Text2VideoAdapter) {
                register(modelNameList, Text2VideoManager.getInstance(), (Text2VideoAdapter) modelService, modelFunctions.getText2video());
            }
            if(modelService instanceof TranslateAdapter) {
                register(modelNameList, TranslateManager.getInstance(), (TranslateAdapter) modelService, modelFunctions.getTranslate());
            }
        });
    }

    private static boolean isTokenChargeEnabled(ModelFunctions modelFunctions) {
        return modelFunctions != null
                && modelFunctions.getChat() != null
                && Boolean.TRUE.equals(modelFunctions.getChat().getTokenCharge());
    }

    @SuppressWarnings("unchecked")
    private static <T> void registerChatModels(List<String> modelNames, AIManager<T> aiManager, T adapter, List<Backend> functions) {
        try {
            if (functions == null) {
                return;
            }
            ModelService original = (ModelService) adapter;
            for (String modelName : modelNames) {
                Backend functionConfig = functions.stream()
                        .filter(Objects::nonNull)
                        .filter(func -> Boolean.TRUE.equals(func.getEnable()))
                        .filter(func -> StrUtil.equals(func.getBackend(), original.getBackend()))
                        .filter(func -> StrUtil.isBlank(func.getModel()) || StrUtil.equals(func.getModel(), modelName))
                        .findFirst()
                        .orElse(null);
                if (functionConfig == null) {
                    continue;
                }
                ModelService cloned = cloneModelService(original);
                if (cloned == null) {
                    continue;
                }
                cloned.setModel(modelName);
                BeanUtil.copyProperties(functionConfig, cloned, CopyOptions.create(null, true));
                cloned.setModel(modelName);
                cloned.setProtocol(ResponseProtocolUtil.normalize(cloned.getProtocol()));
                aiManager.register(modelName, (T) cloned);
            }
        } catch (Exception e) {
            log.error("MultimodalAIManager register chat model error", e);
        }
    }

    private static  <T> void register(List<String> modelNames, AIManager<T> aiManager, T adapter, List<Backend> functions) {
        try {
            if (functions == null) {
                return;
            }
            ModelService original = (ModelService) adapter;
            for (String modelName : modelNames) {
                Backend functionConfig = functions.stream()
                        .filter(Objects::nonNull)
                        .filter(func -> Boolean.TRUE.equals(func.getEnable()))
                        .filter(func -> StrUtil.equals(func.getBackend(), original.getBackend()))
                        .filter(func -> StrUtil.isBlank(func.getModel()) || StrUtil.equals(func.getModel(), modelName))
                        .findFirst()
                        .orElse(null);
                if (functionConfig == null) {
                    continue;
                }
                ModelService cloned = cloneModelService(original);
                if (cloned == null) {
                    continue;
                }
                BeanUtil.copyProperties(functionConfig, cloned, CopyOptions.create(null, true));
                cloned.setModel(modelName);
                if (cloned.getPriority() == null) {
                    cloned.setPriority(0);
                }
                aiManager.register(modelName, (T) cloned);
            }

        } catch (Exception e) {
            log.error("MultimodalAIManager register model error", e);
        }
    }

    private static ModelService cloneModelService(ModelService source) {
        ModelService clone = createAdapter(source.getClass().getName());
        if (clone == null) {
            return null;
        }
        BeanUtil.copyProperties(source, clone, CopyOptions.create(null, true));
        return clone;
    }

    private static boolean doesImplementInterface(String className, String interfaceName) {
        try {
            Class<?> targetClass = ContextLoader.getClass(className);
            Class<?> targetInterface = Class.forName(interfaceName);
            Class<?>[] implementedInterfaces = targetClass.getInterfaces();
            return Arrays.asList(implementedInterfaces).contains(targetInterface);
        } catch (ClassNotFoundException e) {
            log.error("Class not found", e);
            return false;
        }
    }

    private static IWrapper createWrapper(String driver) {
        IWrapper wrapper = null;
        Class<?> clazz = null;
        try {
            clazz = Class.forName(driver);
        } catch (Exception e) {
            log.error("Wrapper class {} not found {}", driver,  e.getMessage());
        }
        if(clazz != null) {
            try {
                wrapper = (IWrapper) clazz.newInstance();
            } catch (Exception e) {
                log.error("wrapper {} newinstance failed  {}", driver,  e.getMessage());
            }
        }
        return wrapper;
    }

    private static @NotNull List<ModelService> convertModels2Services(List<Backend> models) {
        return models.stream()
                // flatmap by drivers
                .flatMap(model -> {
                    if(!model.getEnable()) {
                        return Stream.empty();
                    }
                    //Single drive to multiple drive
                    if (model.getModel() != null && model.getDriver() != null) {
                        if (doesImplementInterface(model.getDriver(), "ai.wrapper.IWrapper")) {
                            IWrapper wrapper = createWrapper(model.getDriver());
                            model.setDrivers(wrapper.getDrivers(model.getModel()));
                        } else {
                            Driver driver = Driver.builder().model(model.getModel()).driver(model.getDriver()).oss(model.getOss()).build();
                            model.setDrivers(Lists.newArrayList(driver));
                        }
                    }

                    // The properties of model are set to default
                    List<Backend> backends = Collections.emptyList();
                    if (model.getDrivers() != null) {
                        backends = model.getDrivers().stream().map(d -> {
                            Backend driver = new Backend();
                            driver.setBackend(model.getName());
                            CopyOptions copyOption = CopyOptions.create(null, true);
                            BeanUtil.copyProperties(model, driver, copyOption);
                            copyOption = CopyOptions.create(null, true);
                            BeanUtil.copyProperties(d, driver, copyOption);
                            driver.setEnable(false);
                            return driver;
                        }).collect(Collectors.toList());
                    }
                    return backends.stream();
                })
                // Use reflection to generate objects
                .map(driver -> {
                    ModelService modelService = createAdapter(driver.getDriver());
                    if (modelService == null) {
                        return null;
                    }
                    CopyOptions copyOption = CopyOptions.create(null, true);
                    BeanUtil.copyProperties(driver, modelService, copyOption);
                    if(driver.getOss() !=null) {
                        try {
                            Field universalOSS = modelService.getClass().getDeclaredField("universalOSS");
                            if(universalOSS.getType() == UniversalOSS.class) {
                                universalOSS.setAccessible(true);
                                universalOSS.set(modelService, OSSManager.getInstance().getOss(driver.getOss()));
                            }
                        } catch (Exception e) {
                            log.error("oss inject failed {}", e.getMessage());
                        }
                    }
                    return modelService;
                })
                // filter by null and verified result
                .filter(modelService -> {
                    if(modelService == null) {
                        return false;
                    }
                    // A DIY box deliberately ships without customer-owned
                    // provider keys. Keep direct adapters available so a
                    // request carrying its own original provider key can use
                    // the stage-1 BYOK route. Other adapters still require
                    // their normal configured credentials to register.
                    return modelService.verify()
                            || (modelService instanceof ILlmAdapter
                            && BringYourOwnKeyRouter.isDirectProviderAdapter((ILlmAdapter) modelService));
                }).collect(Collectors.toList());
    }

    private static ModelService createAdapter(String driver) {
        ModelService modelService = null;
        Class<?> clazz = null;
        try {
            clazz = ContextLoader.getClass(driver);
        } catch (Exception e) {
            log.error( "class {} not fount {}", driver,  e.getMessage());
        }
        if(clazz == null) {
            return null;
        }
        try {
            modelService = (ModelService) clazz.newInstance();
        } catch (Exception e) {
            log.error( "driver {} newinstance failed  {}", driver,  e.getMessage());
        }
        return modelService;
    }
}
