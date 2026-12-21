package com.zj.client.handler.pipeline.git;

import com.zj.client.config.GlobalEnvConfig;
import com.zj.client.handler.pipeline.executer.vo.GitMeta;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.support.exception.ExecuteException;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.eclipse.jgit.api.CloneCommand;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.MergeCommand;
import org.eclipse.jgit.api.MergeCommand.FastForwardMode;
import org.eclipse.jgit.api.MergeResult;
import org.eclipse.jgit.api.RemoteSetUrlCommand;
import org.eclipse.jgit.lib.NullProgressMonitor;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.RefSpec;
import org.eclipse.jgit.transport.URIish;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.AbstractTreeIterator;
import org.eclipse.jgit.treewalk.CanonicalTreeParser;
import org.springframework.stereotype.Component;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

/**
 * git 拉取与合并。
 *
 * <p>每次构建直接重新 clone 远端仓库既慢又会并发写同一个工作区。这里按 git 地址维护
 * 一个 bare mirror 缓存（只 fetch 增量），每次构建再从本地 mirror clone 到按 recordId
 * 隔离的工作区，克隆后把 origin 恢复成真实远端地址以保证后续 push 可用</p>
 *
 * @author guyuelan
 * @since 2023/3/29
 */
@Slf4j
@Component
public class GitOperator implements IGitProcessor {
  public static final String ORIGIN = "origin";

  private static final String GIT_SUFFIX = ".git";
  private static final String ALL_BRANCHES_REFSPEC = "+refs/heads/*:refs/heads/*";
  private static final String REFS_HEADS = "refs/heads/";
  private static final String REFS_REMOTES = "refs/remotes/";

  private final GlobalEnvConfig globalEnvConfig;
  private final Map<String, ReentrantLock> mirrorLocks = new ConcurrentHashMap<>();

  public GitOperator(GlobalEnvConfig globalEnvConfig) {
    this.globalEnvConfig = globalEnvConfig;
  }

  @Override
  public Git pullCodeFromGit(GitMeta gitMeta, String branch, String workspace) throws Exception {
    disableSSLValidation();
    File mirrorDir = getOrUpdateMirror(gitMeta);
    File workspaceDir = new File(workspace);
    prepareWorkspaceDir(workspaceDir);

    // 从本地 mirror 克隆，不再每次走远端传输
    CloneCommand cloneCommand = Git.cloneRepository()
        .setURI(mirrorDir.getAbsolutePath())
        .setDirectory(workspaceDir)
        .setRemote(ORIGIN)
        .setCloneAllBranches(true)
        .setProgressMonitor(NullProgressMonitor.INSTANCE);
    if (StringUtils.isNotBlank(branch)) {
      cloneCommand.setBranch(branch);
    }
    Git git = cloneCommand.call();
    try {
      // 本地克隆后 origin 指向 mirror 路径，恢复成真实地址，push 才能到远端
      RemoteSetUrlCommand remoteSetUrl = git.remoteSetUrl();
      remoteSetUrl.setName(ORIGIN);
      remoteSetUrl.setUri(new URIish(gitMeta.getGitUrl()));
      remoteSetUrl.call();
    } catch (Exception e) {
      git.close();
      throw e;
    }
    return git;
  }

  private File getOrUpdateMirror(GitMeta gitMeta) throws Exception {
    File cacheRoot = new File(globalEnvConfig.getGitCacheRoot());
    if (!cacheRoot.exists() && !cacheRoot.mkdirs()) {
      throw new IOException("create git cache dir error: " + cacheRoot.getAbsolutePath());
    }
    String key = sha256(gitMeta.getGitUrl());
    File mirrorDir = new File(cacheRoot, key + GIT_SUFFIX);
    ReentrantLock lock = mirrorLocks.computeIfAbsent(key, k -> new ReentrantLock());
    lock.lock();
    try {
      if (isValidBareRepository(mirrorDir)) {
        fetchMirror(mirrorDir, gitMeta);
      } else {
        if (mirrorDir.exists()) {
          log.warn("git mirror is invalid, rebuild it path={}", mirrorDir.getAbsolutePath());
          FileUtils.deleteQuietly(mirrorDir);
        }
        cloneMirror(gitMeta, mirrorDir);
      }
      return mirrorDir;
    } catch (Exception e) {
      // 半成品目录会让后续任务误认为缓存可用，出错时直接删除
      FileUtils.deleteQuietly(mirrorDir);
      throw e;
    } finally {
      lock.unlock();
    }
  }

  private void cloneMirror(GitMeta gitMeta, File mirrorDir) throws Exception {
    log.info("clone git mirror url={} path={}", gitMeta.getGitUrl(), mirrorDir.getAbsolutePath());
    try (Git git = Git.cloneRepository()
        .setURI(gitMeta.getGitUrl())
        .setDirectory(mirrorDir)
        .setBare(true)
        .setCloneAllBranches(true)
        .setCredentialsProvider(getCredentials(gitMeta))
        .setProgressMonitor(NullProgressMonitor.INSTANCE)
        .call()) {
      log.info("clone git mirror success url={}", gitMeta.getGitUrl());
    }
  }

  private void fetchMirror(File mirrorDir, GitMeta gitMeta) throws Exception {
    try (Git git = Git.wrap(
        new FileRepositoryBuilder().setGitDir(mirrorDir).setBare().build())) {
      git.fetch()
          .setRemote(ORIGIN)
          .setRefSpecs(new RefSpec(ALL_BRANCHES_REFSPEC))
          .setRemoveDeletedRefs(true)
          .setForceUpdate(true)
          .setCredentialsProvider(getCredentials(gitMeta))
          .setProgressMonitor(NullProgressMonitor.INSTANCE)
          .call();
    }
  }

  private boolean isValidBareRepository(File mirrorDir) {
    return mirrorDir.isDirectory()
        && new File(mirrorDir, "HEAD").isFile()
        && new File(mirrorDir, "objects").isDirectory()
        && new File(mirrorDir, "refs").isDirectory();
  }

  private void prepareWorkspaceDir(File workspaceDir) throws IOException {
    if (workspaceDir.exists()) {
      FileUtils.deleteDirectory(workspaceDir);
    }
    FileUtils.forceMkdirParent(workspaceDir);
  }

  private UsernamePasswordCredentialsProvider getCredentials(GitMeta gitMeta) {
    return new UsernamePasswordCredentialsProvider(gitMeta.getTokenName(), gitMeta.getToken());
  }

  private static String sha256(String value) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] hash = digest.digest(StringUtils.defaultString(value).getBytes(StandardCharsets.UTF_8));
      StringBuilder builder = new StringBuilder(hash.length * 2);
      for (byte b : hash) {
        builder.append(Character.forDigit((b >> 4) & 0xF, 16));
        builder.append(Character.forDigit(b & 0xF, 16));
      }
      return builder.toString();
    } catch (Exception e) {
      throw new IllegalStateException("hash git url error", e);
    }
  }

  private void disableSSLValidation() throws Exception {
    TrustManager[] trustAllCerts = new TrustManager[]{
            new X509TrustManager() {
              public X509Certificate[] getAcceptedIssuers() {
                return null;
              }

              public void checkClientTrusted(X509Certificate[] certs, String authType) {
              }

              public void checkServerTrusted(X509Certificate[] certs, String authType) {
              }
            }
    };

    SSLContext sc = SSLContext.getInstance("TLS");
    sc.init(null, trustAllCerts, new java.security.SecureRandom());
    HttpsURLConnection.setDefaultSSLSocketFactory(sc.getSocketFactory());
    HttpsURLConnection.setDefaultHostnameVerifier((hostname, session) -> true);
  }

  @Override
  public MergeResult createTempBranch(GitMeta gitMeta, List<String> branches, String workspace)
      throws Exception {
    try (Git git = pullCodeFromGit(gitMeta, gitMeta.getMainBranch(), workspace)) {
      hasDifferencesWithMaster(branches, git, gitMeta.getMainBranch());

      String tempBranch = getTempBranchName();
      git.checkout().setCreateBranch(true).setName(tempBranch).call();

      MergeCommand mergeCommand = git.merge().setCommit(true).setFastForward(FastForwardMode.NO_FF)
          .setMessage("Merge temp Branches.");
      getBranchesRef(git, branches).forEach(mergeCommand::include);
      MergeResult mergeResult = mergeCommand.call();
      if (mergeResult.getMergeStatus().isSuccessful()) {
        Ref repositoryRef = git.getRepository().findRef(tempBranch);
        git.push().add(repositoryRef)
            .setCredentialsProvider(getCredentials(gitMeta))
            .call();
      }
      return mergeResult;
    }
  }

  /**
   * 如果合并的分支与master无差异不支持发布
   */
  private void hasDifferencesWithMaster(List<String> branches, Git git, String mainBranch) throws Exception {
    for (String branch : branches) {
      ObjectId branchHead = git.getRepository().resolve(ORIGIN + "/" + branch);
      ObjectId masterHead = git.getRepository().resolve(ORIGIN + "/" + mainBranch);

      // 比较两个分支的差异
      boolean hasDifferences = git.diff()
          .setOldTree(prepareTreeParser(git.getRepository(), masterHead))
          .setNewTree(prepareTreeParser(git.getRepository(), branchHead)).call().iterator()
          .hasNext();

      if (!hasDifferences) {
        String msg = String.format(ErrorCode.BRANCH_NOT_DIFF.getMessage(), branch);
        throw new ExecuteException(msg);
      }
    }
  }

  @Override
  public List<Ref> getBranchesRef(Git git, List<String> branches) {
    Map<String, Ref> allRefs = git.getRepository().getAllRefs();
    return allRefs.keySet().stream().filter(refName -> {
      String branch = parseBranchFromRef(refName);
      return branches.contains(branch);
    }).map(allRefs::get).collect(Collectors.toList());
  }

  private String getTempBranchName() {
    String timeNow = new SimpleDateFormat("yyyyMMddHHmmss").format(new Date());
    return "temp_" + timeNow;
  }

  private String parseBranchFromRef(String ref) {
    if (ref.startsWith(REFS_HEADS)) {
      return ref.substring(REFS_HEADS.length());
    }
    if (ref.startsWith(REFS_REMOTES)) {
      //refs/remotes/origin/feature/foo 需要去掉远端名，保留完整分支名
      int index = ref.indexOf("/", REFS_REMOTES.length());
      return index > 0 ? ref.substring(index + 1) : ref;
    }
    return ref;
  }

  private static AbstractTreeIterator prepareTreeParser(Repository repository, ObjectId objectId)
      throws IOException {
    try (RevWalk walk = new RevWalk(repository)) {
      RevCommit commit = walk.parseCommit(objectId);
      RevTree tree = walk.parseTree(commit.getTree().getId());

      CanonicalTreeParser treeParser = new CanonicalTreeParser();
      try (ObjectReader objectReader = repository.newObjectReader()) {
        treeParser.reset(objectReader, tree.getId());
      }

      walk.dispose();
      return treeParser;
    }
  }
}
